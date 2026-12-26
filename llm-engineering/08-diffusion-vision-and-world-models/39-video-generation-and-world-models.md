[← LLM Engineering Index](../README.md) · Chapter 39 of 44 · Track: Diffusion, Vision & World Models

# 39. Video Generation & Interactive World Models

> **A modern video generator is a 3D spatiotemporal codec running FlashAttention over compressed video blocks; an interactive world model turns that same backbone into a neural game engine that renders the next frame live from a KV-cached history plus player or robot actions. This chapter scales Chapter 38's VAE + DiT blueprint into 3D spacetime, native audio-video, and real-time world simulation—closing Track 08 and setting up Deep RL.**

---

## 1. The Engineering Problem

Chapter 38 solved `1024 × 1024` still images by compressing pixels into `4,096` latent tokens and denoising them in parallel inside an MMDiT. Add a time axis—just **5 seconds of 720p (`1280 × 720`) video at 24 fps (`120` frames)**—and the still-image stack collapses under four hard engineering walls:

- **Quadratic spacetime explosion:** Running a 2D `f8` image VAE frame-by-frame produces `3,600` patch tokens per frame × `120` frames = **`432,000` tokens** (`186.6B` attention scores per head per ODE step)—and compresses adjacent frames independently, causing relentless high-frequency shimmer.
- **Temporal amnesia & occlusion failure:** Early video models bolted cheap 1D temporal layers onto frozen 2D spatial backbones. When a person walks behind a pillar or the camera pans 180 degrees, objects morph or vanish because tokens cannot attend freely across 3D spacetime.
- **Uncanny silent clips:** Bolting post-hoc foley or dubbing onto a finished silent video breaks lip-sync, footsteps, and room acoustics because sound and motion never shared a causal representation.
- **Offline latency blocks interactivity:** Full-clip bidirectional diffusion denoises all 120 frames simultaneously. You cannot steer frame 45 with a live `WASD` keypress or robot torque command when frame 120 is already coupled into step 1.

Solving these four walls split frontier 2025–2026 visual generation into two converging architectures: **offline cinematic audio-video DiTs** (**Veo 3**, **Wan 2.2**, **Kling 2.6**, **HunyuanVideo**, **Sora 2**) and **real-time interactive or predictive world models** (**DeepMind Genie 3**, **NVIDIA Cosmos**, **World Labs Marble**, **Odyssey**, **Meta V-JEPA 2**).

---

## 2. The Mental Model in One Picture

Compare how an **offline 3D video DiT** processes an entire clip in one bidirectional pass versus how a **causal world model** streams frames live like an autoregressive LLM decoder:

```text
  A. OFFLINE FULL-CLIP 3D VIDEO DiT (Veo 3, Wan 2.2, HunyuanVideo)
  ================================================================
  [Text Prompt] + [Noisy 3D Video Latents] + [Noisy Audio Latents]
                         |
                         v  (All T' frames attend bidirectionally)
        +------------------------------------------------+
        |  3D DiT / MMDiT + 3D RoPE + Sparse Attention   |
        |  [Frame 1] <--> [Frame 2] <--> ... <--> [T']   |
        |  (Loop 20-50 ODE steps over full clip at once) |
        +------------------------------------------------+
                         |
                         v  Decode ONCE at the end
          [3D Video VAE Dec] + [Audio VAE Dec] -> MP4 Clip

  B. REAL-TIME CAUSAL WORLD MODEL (Genie 3, Self-Forcing, Cosmos)
  ================================================================
  [Clean Past Frames z_1..z_(t-1)]   [Live Action a_t: WASD/Arm]
                 |                                 |
                 v  Stored once                    v  Injected via
         +---------------+                           adaLN / Cross
         | Rolling Video |                                 |
         |   KV Cache    |-----> [ Causal 3D DiT ] <-------+
         +---------------+       (4 distilled steps)
                 ^                       |
                 | append clean z_t      v
                 +--------------- [ New Frame z_t ]
                                         |
                                         v  Streaming 3D VAE Dec
                                  Live 720p @ 24 fps
```

Offline DiTs maximize global narrative coherence and multi-shot aesthetics by letting future frames attend back to past frames. Causal world models trade bidirectional lookahead for **sub-50 ms per-frame interactivity** by treating past video latents exactly like an LLM prefill KV cache.

---

## 3. How It Actually Works

### 3.1 The 3D Spacetime Explosion & Causal 3D VAEs

A 2D image VAE ignores the single biggest source of redundancy in video: **95%+ of pixels barely move between adjacent frames**. Modern video stacks replace the 2D codec with a **Causal 3D Video VAE** that compresses time and space jointly (`4×8×8` or `4×16×16` in `T × H × W`).

Why **causal** 3D convolutions along the time axis? Two systems invariants drive the design:

1. **Unified image + video training (`4n + 1` rule):** Frame 0 encodes using purely spatial layers (zero temporal lookahead), while subsequent frames compress in causal chunks of `4` (`T' = 1 + (T - 1) / 4`). A single image (`T = 1 → T' = 1`) and a 5-second clip (`T = 121 → T' = 31`) share the exact same VAE and DiT—letting billions of crisp still photos teach appearance while video clips teach motion and physics.
2. **Streaming decode compatibility:** Because latent frame `k` depends only on pixel frames `≤ 4k`, the exact same causal VAE decoder can stream live frames out of an interactive world model using a small sliding feature cache without waiting for future frames.

```text
  CAUSAL 3D VIDEO VAE (4x Temporal Compression, 4n + 1 Rule)
  ----------------------------------------------------------
  Input frames:  [f0] | [f1 f2 f3 f4] | [f5 f6 f7 f8] | ...
                   |          |                |
                   v          v                v  (causal only!)
  Latent grid:   [z0]       [z1]             [z2]       ...
                 (2D)    (f0..f4 ctx)     (f1..f8 ctx)

  Image batch:  T =   1 frame  -> T' =  1 latent frame
  5s @ 24fps:   T = 121 frames -> T' = 31 latent frames
```

Now run the exact token math on a **5-second, 24 fps, 720p (`1280 × 720`, `120–121` frames)** clip (`331.8M` raw RGB values):

| Codec + Patchify | Latent Grid (`T'×H'×W'`) | DiT Tokens | Scores / Head |
| :--- | :--- | :--- | :--- |
| **2D `f8` VAE** + `2×2` | `120 × 160 × 90` | `432,000` | `186.6B` (`1×`) |
| **3D `4×8×8`** + `1×2×2` | `31 × 160 × 90` | `111,600` | `12.5B` (`15×` ↓) |
| **3D `4×8×8`** + `2×2×2` | `31 × 160 × 90` | `57,600` | `3.3B` (`56×` ↓) |
| **3D `4×16×16`** + `1×2×2`* | `31 × 80 × 44` | `27,280` | `0.74B` (`251×` ↓) |

*\*`4×16×16` VAE (Wan 2.2 `TI2V-5B` style) on `1280 × 704` pad-aligned to 32 (`4×32×32` net compression); `480p` (`832 × 480`, `81` frames) on `4×8×8` lands at `32,760` tokens.*

Trace one full denoising step through a `14B` 3D DiT at 720p (`4×8×8` VAE):

```text
  1. Noisy 3D latent z_t:  (16, 31, 90, 160)   Causal 3D VAE vol
  2. Patchify (1x2x2):     (111600, 5120)      31 * 45 * 80 tokens
  3. 3D RoPE head split:   d_head = (d_t, d_y, d_x) rotary axes
  4. Context Parallelism:  Split 111.6k across 4-8 GPUs (Ulysses)
  5. 40 DiT blocks:        3D Self-Attn + Text Cross-Attn + FFN
  6. Unpatchify -> v_hat:  (16, 31, 90, 160)   velocity update
  7. After N steps -> Dec: (3, 121, 720, 1280) RGB (runs ONCE!)
```

Because **3D RoPE** assigns separate rotary frequency subspaces to `(t, y, x)`, the DiT handles variable clip lengths, portrait `9:16` reels, and widescreen `16:9` frames without learned positional tables. And at `30k–112k` tokens per sequence, video training and serving directly reuse the LLM **Context Parallelism** stack from Chapter 25—**DeepSpeed-Ulysses** (all-to-all head sharding within a node) and **Ring Attention** (overlapping KV passes across nodes).

### 3.2 Full 3D Attention, Sparse Video Attention & Timestep MoE

Early video models (e.g., Stable Video Diffusion, AnimateDiff) used **factorized attention**: run 2D spatial attention per frame, then cheap 1D temporal attention along each fixed pixel column `(y, x)`. Factorized attention breaks down on fast camera pans or occlusions because a moving car shifts from `(x_1, y_1)` to `(x_2, y_2)`—the 1D temporal track loses it completely, causing identity morphing.

**Full 3D Spacetime Attention** lets every spacetime patch attend to every other patch across all frames, immediately fixing object permanence and 3D camera orbits—at the cost of making self-attention 70–85% of inference runtime. Four 2025–2026 systems techniques cut that bottleneck dramatically:

```text
  ATTENTION & SCALING EVOLUTION IN 3D VIDEO DiTs
  --------------------------------------------------------------
  Factorized (2D+1D) : Fast, but fails pans & occlusions
  Full 3D Dense      : Strong 3D permanence, O((T'*H'*W')^2)
  Block-Sparse 3D    : Sliding Tile Attn / Radial O(n log n)
  Kernel + Cache     : SageAttention (INT8/FP8) + TeaCache skip
  Timestep MoE       : Wan 2.2 SNR router (High-t vs. Low-t exp)
```

- **Block-Sparse Video Attention (Sliding Tile & Radial Attention):** Pretrained video DiTs exhibit strong 3D locality and *spatiotemporal energy decay*—post-softmax attention weights drop sharply with spatial and temporal distance. **Sliding Tile Attention (STA)** groups contiguous tokens into hardware-aligned 3D tiles so GPU warp groups skip masked blocks with zero mask overhead (`1.6×–10×` attention speedups over FlashAttention-3). **Radial Attention** shrinks the spatial attention radius as temporal distance grows, reducing complexity to `O(n log n)` (`1.9×` faster inference on Wan 2.1 / HunyuanVideo and `4.4×` cheaper long-video fine-tuning).
- **SageAttention + TeaCache:** These stack orthogonally on top of sparse attention. **SageAttention** quantizes `Q/K` matmuls to **INT8/FP8** with per-block smoothing to accelerate attention kernels, while **TeaCache (Timestep Embedding Aware Cache)** tracks modulated timestep-embedding drift between consecutive ODE steps and skips redundant DiT blocks whenever the velocity estimate barely changes—combining for **30–55% wall-clock speedups** with minimal VBench degradation.
- **Timestep-Routed MoE (Wan 2.2):** Denoising high-noise steps (global scene layout, camera trajectory, physics) demands completely different representations than low-noise steps (skin pores, hair strands, specular glint). **Wan 2.2** splits capacity into two **`14B` experts** (`27B` total parameters, `14B` active per step) switched dynamically by the **Signal-to-Noise Ratio (SNR)** threshold—doubling capacity at identical per-step compute to a dense `14B` model.

| Technique | Level | Training Req. | Typical Impact |
| :--- | :--- | :--- | :--- |
| **Sliding Tile Attn** | 3D block sparse | Free / light FT | `1.6×–10×` faster attn |
| **Radial Attention** | `O(n log n)` decay | Free / LoRA FT | `1.9×` infer, `4.4×` FT |
| **SageAttention** | INT8/FP8 `QK^T` | Training-free | `2×–3×` faster attn |
| **TeaCache** | Step-skip cache | Training-free | `1.5×–2.2×` wall-clock |
| **Wan 2.2 SNR-MoE** | Timestep experts | Pretrained | `2×` capacity, `1×` FLOPs |

### 3.3 Native Joint Audio-Video Generation

Before 2025, AI video shipped mute; pipelines ran a separate video-to-audio foley model after RGB decoding. Post-hoc dubbing systematically fails on dialogue, instruments, and sharp physical impacts because silent frames strip away sub-frame acoustic cues (exact plosive onset, material resonance, and room reverberation).

The 2025–2026 inflection point—launched by **Google DeepMind Veo 3** and matched by **Sora 2**, **Kling 2.6**, **Seedance 2.0**, and open audio-video DiTs—is **native joint audio-video flow matching**:

```text
  RGB Frames (24fps) -> [3D Video VAE] -> z_v (T' x H' x W', C_v)
                                                |
  Stereo 48kHz Audio -> [1D Audio VAE] -> z_a (T_a, C_a)
                                                |
  Shared temporal RoPE timestamps:  t_audio(i) == t_video(j)
                                                v
      +---------------------------------------------------+
      |  Joint Audio-Video MMDiT (Bidirectional Attention)|
      |  Video tokens <-> Audio tokens <-> Text tokens    |
      +---------------------------------------------------+
                    |                         |
                    v                         v
            Velocity v_video          Velocity v_audio
```

By encoding stereo audio via a 1D waveform/Mel VAE and assigning **aligned temporal RoPE coordinates** so millisecond `t` in the audio stream aligns with frame `t` in the 3D video stream, sound and vision co-evolve on every ODE step. That shared representation fixes three failure modes post-hoc foley never cracked:

- **Sub-frame lip-sync & dialogue:** Mouth shapes, jaw tension, and breath intake denoise jointly with phoneme bursts instead of trying to dub speech onto already-frozen lips.
- **Causal impact transients:** Footsteps, slamming doors, and shattering glass align to the exact millisecond of visual contact because both streams attend to the same event tokens.
- **Scene-matched room acoustics:** Visual cues (tiled subway tunnel vs. snowy forest) directly condition stereo reverb and ambient noise floor without separate acoustic prompts.

Open-weight ecosystems (**LTX-Video** and **Wan** audio-video pipelines) follow the exact same dual-stream latent alignment pattern popularized by **Veo 3**, **Sora 2**, and **Kling 2.6**.

### 3.4 Real-Time Interactive World Models: Diffusion Forcing & Self-Forcing

Turning a video generator into an **interactive world model** requires breaking the bidirectional full-clip assumption. You must render frame `t` before frame `t + 1`'s player keypress or robot torque command `a_(t+1)` even exists—within a **`≤ 42 ms`** budget (`24 fps`).

```text
  1. FULL-CLIP BIDIRECTIONAL (Offline: shared noise t)
     [z_1(t)] <--> [z_2(t)] <--> [z_3(t)] <--> [z_4(t)]  (No live a_t)

  2. DIFFUSION FORCING (Causal: independent per-frame noise)
     [z_1(0)] ---> [z_2(0)] ---> [z_3(0)] ---> [z_4(t_new) + a_4]
      |_____________ Clean KV Cache ____________|   (denoise 4 steps)

  3. SELF-FORCING (Fixes train/test exposure bias)
     Roll out OWN generated KV cache DURING training -> video loss!
```

Three breakthroughs turned neural simulation into shipping real-time engines:

- **Diffusion Forcing (independent per-frame noise):** Instead of one noise level `t` per clip, **Diffusion Forcing** trains a causal DiT with an **independent noise level `t_i`** per frame (or small 1–4 latent frame chunk). At runtime, past frames remain at `t_i = 0` inside a **KV cache**, while only the newest frame chunk steps from noise `1 → 0` conditioned on the live action `a_t`.
- **CausVid & Self-Forcing (eliminating exposure bias):** Naively rolling out a causal diffusion model causes **exposure bias**: trained only on clean ground-truth histories, the model collapses into neon mush within 3–5 seconds when fed its own slightly imperfect predictions. **CausVid** distilled bidirectional teachers into 4-step causal generators; **Self-Forcing** goes further by running **actual autoregressive KV-cached rollouts inside the training loop** with a holistic video distribution-matching loss. Paired with a **rolling KV cache** and pinned **attention-sink** anchor frames (Chapter 27), Self-Forcing streams long-horizon video stably in real time on a single GPU.
- **Playable Simulators & Persistent 3D Worlds:** **Google DeepMind Genie 2 & Genie 3**, **Odyssey**, and **Oasis** inject discrete/continuous controls (`WASD`, mouse look, or mid-session text events like `"trigger a snowstorm"`) into `adaLN` and cross-attention layers. **Genie 3** streams **720p at 24 fps** with visual memory persisting for minutes—look away from a painted wall, walk around a corner, return, and your marks remain intact. **World Labs Marble** takes a geometric hybrid approach: generating explicit **3D Gaussian Splats and textured meshes** from prompts or video so game engines (Unreal/Unity) get zero-drift 3D persistence natively.

Look at why distillation and KV caching are non-negotiable for real-time playability—run the **`24 fps` frame budget (`41.7 ms/frame`)**:

```text
  REAL-TIME 24 FPS FRAME BUDGET (41.7 ms TOTAL PER NEW FRAME)
  --------------------------------------------------------------
  Action encode + RoPE offset        :  ~1 ms
  Causal DiT (4 distilled steps, FP8): ~28 ms  (reuses KV cache!)
  Streaming 3D Causal VAE decode     :  ~8 ms  (1 latent chunk)
  Network / frame display overhead   :  ~4 ms
  --------------------------------------------------------------
  Standard 50-step CFG (100 passes)  : >700 ms/frame (unplayable)
```

Every systems lever from Track 06 (KV caching, FP8 tensor cores, attention sinks) and Chapter 37 (few-step distribution-matching distillation, CFG baking) converges inside that `41.7 ms` window.

### 3.5 Pixel World Models vs. Latent Predictive World Models (V-JEPA 2)

Interactive pixel simulators are ideal for human playtesting and camera-in-the-loop autonomous driving (e.g., **Waymo World Model** simulating snow on the Golden Gate Bridge or **NVIDIA Cosmos**). **NVIDIA Cosmos** organizes physical AI around three modular world foundation pillars: **Cosmos-Predict** (diffusion and autoregressive future world rollouts), **Cosmos-Transfer** (Sim2Real video generation guided by depth, segmentation, and LiDAR controls), and **Cosmos-Reason** (a physical-commonsense VLM for embodied planning).

Yet for dexterous robotic control, predicting every blade of grass wastes 90% of model capacity on stochastic, task-irrelevant pixel noise. **Meta V-JEPA 2** (`1.2B` ViT pretrained on `> 1M` hours of video; refined in **V-JEPA 2.1** with dense hierarchical losses) strips out the pixel decoder entirely and predicts future world states strictly in **abstract latent space**:

```text
  Current Obs x_t  --> [ Context Encoder ] --+
                                             v
  Candidate a_t    --> [ Latent Predictor ] ---> z_hat_(t+1)
                                                      |
  Goal Image x_g   --> [ Target Encoder ] ----> z_g   |
                                                 \   /
               MPC Planning: argmin_(a) || z_hat - z_g ||_1
```

Because there is no pixel reconstruction loss, V-JEPA 2 ignores lighting shimmer and background clutter while focusing purely on object permanence, mass, and contact dynamics. Post-training an action-conditioned predictor (**V-JEPA 2-AC**) on **fewer than 62 hours of unlabeled robot trajectories** unlocked zero-shot pick-and-place manipulation on physical Franka arms in unseen labs—planning directly in latent space without task-specific rewards.

### 3.6 Video Data Curation, Evaluation & Post-Training

Just as image pretraining lives or dies by caption quality, video pretraining hinges on a **temporal data pipeline**: shot-boundary detection (splitting multi-cut clips so the DiT does not learn sudden jump cuts), optical-flow filtering (dropping static talking heads and shaky blurry footage), and **dense video-VLM re-captioning** that explicitly narrates camera trajectory, subject motion, and acoustic events.

At evaluation time, just as `FID` lost authority for still images (Chapter 38), **FVD (Fréchet Video Distance)** fails badly for frontier video: a clip where water flows uphill or an object passes straight through a solid table can still earn a strong FVD if its texture statistics match real footage.

| Metric / Signal | What It Measures | Blind Spot | 2025–2026 Role |
| :--- | :--- | :--- | :--- |
| **FVD** | Feature dist. vs real | Blind to gravity/physics | Legacy sanity check only |
| **VBench / 2.0** | Intrinsic physics & faith | Proxy VLM bias | Primary automated suite |
| **VLM Physics Judge** | Causality & motion QA | Subtle contact glitches | RL/DPO reward & filtering |
| **Human Elo Arena** | Blind A/B user pref | Costly, slow turnaround | Release gold standard |

Frontier video labs now mirror LLM post-training (Track 05): after multi-stage resolution pretraining (cheap low-res clips first, then 720p–4K fine-tuning), they run **VideoDPO** or **Flow-GRPO** using human preference pairs, optical-flow smoothness scores, and VLM physics verifiers to suppress hand morphing, camera jitter, and causality violations.

---

## 4. What Ships in Production (2025–2026)

| System | Paradigm & Scale | Key Technical Edge | Primary Use Case |
| :--- | :--- | :--- | :--- |
| **Google Veo 3 / 3.1** | Joint A/V 3D DiT | Native 48kHz audio + 4K/24fps | Cinematic ads, dialogue clips |
| **Alibaba Wan 2.2** | `27B/14B` MoE DiT | SNR-routed experts, `4×16×16` VAE | Open-weights LoRA & on-prem |
| **HunyuanVideo / Kling 2.6** | `13B` / Prop A/V DiT | Open ecosystem / single-pass A/V | Local ComfyUI / commercial |
| **DeepMind Genie 3** | Causal AR World Mod | Live `720p @ 24fps`, multi-min mem | Interactive sims, agent RL |
| **NVIDIA Cosmos** | Diffusion + AR WFMs | Predict / Transfer / Reason suite | Robotics & AV Sim2Real data |
| **Meta V-JEPA 2 / 2.1** | `1.2B` Latent JEPA | Pixel-free physics, `<62h` robot AC | Zero-shot robotic MPC control |

*Ecosystem notes:* **OpenAI Sora 2** helped cement native synchronized audio-video and multi-shot narrative physics before OpenAI retired its Sora product line in 2026—a reminder never to hard-couple production video workflows to a single closed API. Meanwhile, **World Labs Marble** and **Odyssey** expand interactive simulation into persistent, exportable 3D worlds.

### Production Video Steering (I2V, Camera & Multi-Control)

Text-only video prompts are too under-specified for commercial production or robotics pipelines. Shipping workflows steer 3D DiTs with three lightweight conditioning mechanisms:

- **Image-to-Video (I2V) & First/Last Keyframes:** Encode a crisp reference image (often generated by Chapter 38's FLUX/Qwen-Image stack) with the 3D VAE and concatenate its latent + binary visibility mask channel-wise into `z_t`. Pinning both frame 0 and frame `T` turns the DiT into a controllable motion interpolator.
- **Camera Trajectory Control:** Inject per-frame 6-DoF camera extrinsics as **Plücker ray embeddings** (ray origin × direction per spatial patch) directly into patch embeddings so directors can specify exact dolly zooms, cranes, and orbits.
- **Structural Multi-Control (Sim2Real):** Frameworks like **NVIDIA Cosmos-Transfer** feed aligned depth maps, semantic segmentation masks, edge maps, or 3D bounding-box renders through parallel control branches to turn crude 3D game-engine rollouts into photorealistic camera feeds for autonomous vehicles and warehouse robots.

---

## 5. Trade-Offs & Production Gotchas

Choose the right spatiotemporal architecture for your latency, memory, and physics constraints:

| Dimension | Offline 3D Video DiT | Causal World Model | Latent JEPA (V-JEPA 2) |
| :--- | :--- | :--- | :--- |
| **Attention Mask** | Full / Sparse 3D bidir | Causal + rolling KV cache | Masked latent predictor |
| **Latency** | `15–180s` per 5–10s clip | `~40ms/frame` (`24 fps`) | `<20ms` latent rollout |
| **Live Actions** | No (prompt/control pre) | Yes (`WASD`, torque, text) | Yes (MPC action search) |
| **Output & Best Fit** | 4K A/V cinema & ads | Playable sims, RL envs | Robot control, video QA |

Five production failure modes bite almost every engineering team deploying video or world models:

- **Autoregressive "world drift" past 10–60 seconds:** Even with Self-Forcing and rolling KV caches, pixel-streaming world models slowly accumulate blur, saturation shift, or altered geometry over long rollouts. If strict spatial permanence matters across multi-minute exploration, anchor the stream to an explicit 3D cache (Gaussian Splat / mesh) or periodic keyframe re-grounding.
- **3D VAE tiling seam flicker:** Decoding a `1280 × 720 × 121` latent volume in one pass easily spikes past `24 GB` VRAM. Turning on naive spatial or temporal VAE tiling immediately introduces visible grid seams and luminance pulses at tile boundaries. Always use **overlapping spatiotemporal tile windows with linear feather blending**.
- **Physics & causality hallucinations:** Video DiTs learn visual priors far better than rigid-body conservation laws—liquids occasionally climb uphill, tools bend like rubber during grasps, and interacting hands fuse. For robotics or AV synthetic data (e.g., **Cosmos-Transfer**), anchor rollouts with explicit depth/edge/3D-box controls and run automated VLM physics rejection sampling before downstream training.
- **GPU serving cost without the acceleration stack:** Running a `14B` full-3D video DiT naively at 720p takes minutes per clip or demands 4–8 H100s with Context Parallelism. In production, stack **FP8 weights + SageAttention + Sparse 3D Attention (STA/Radial) + TeaCache** (or 4-step causal/adversarial distillation) to cut inference latency `3×–8×`, while watching for motion flattening on VBench-2.0.
- **`FVD` blind spots & vendor lock-in:** Never promote a checkpoint or quantization recipe off `FVD` or `PSNR` alone—both reward smooth, low-motion clips over crisp dynamic physics. Gate releases on **VBench-2.0 intrinsic faithfulness** plus human A/B checks, and place a provider-agnostic router in front of closed video APIs so deprecations (like Sora 2) never break pipelines.

---

## 6. 60-Second Cheat Sheet

- **3D Causal VAE makes video tractable:** Compressing a 5s, 24 fps, 720p clip (`120–121` frames) via `4×8×8` or `4×16×16` causal VAEs shrinks `432,000` frame-by-frame tokens down to `27k–112k` 3D spacetime tokens (`15×–251×` less attention) while keeping frame 0 purely spatial (`4n + 1`) so images and videos train in one unified backbone.
- **Scaling 3D DiTs:** Full 3D spacetime attention + **3D RoPE** solved occlusion amnesia; **Sliding Tile / Radial Attention**, **SageAttention (INT8/FP8)**, **TeaCache**, Context Parallelism, and **SNR-routed MoE** (**Wan 2.2**) make 3D attention production-viable.
- **Native Audio-Video:** Jointly denoising 3D video and 1D audio latents with **aligned temporal RoPE** (**Veo 3**, **Kling 2.6**, **Sora 2**) replaced brittle post-hoc foley with synchronized lip movement, impacts, and room acoustics.
- **Offline Clips → Real-Time World Models:** **Diffusion Forcing** (independent per-frame noise), **KV-cached history**, **Self-Forcing** (rollout training to kill exposure bias), and 4-step distillation turn video DiTs into `24 fps` action-conditioned neural game engines (**DeepMind Genie 3**, **NVIDIA Cosmos**).
- **Pixel vs. Latent World Models:** Render pixels when humans or vision-only agents need photorealistic sims (**Genie 3**, **Cosmos**); predict abstract latents when robots need fast, noise-free physical planning (**Meta V-JEPA 2**).
- **Track 08 → Track 09 Bridge:** Once a neural world model can simulate transitions `s_(t+1) ~ P(· | s_t, a_t)` interactively in real time—as DeepMind's **SIMA 2** agent already does inside Genie worlds—the next question is how an agent learns optimal sequential policies inside that simulator. **Chapter 40** opens **Track 09 (Deep RL Foundations)** with MDPs, imitation learning, and policy gradients.

---

**Previous:** [38. Vision Backbones: VAE, CLIP/SigLIP, DiT & MMDiT](38-vision-architectures-vae-clip-dit-and-guidance.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [40. MDPs, Imitation Learning & Policy Gradients](../09-deep-rl-foundations/40-mdps-imitation-and-policy-gradients.md)
