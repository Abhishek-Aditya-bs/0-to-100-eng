[← LLM Engineering Index](../README.md) · Chapter 28 of 44 · Track: Inference & Serving

# 28. Prefix Caching (RadixAttention), Chunked Prefill & Engines

> **Prefix caching is a content-addressed CDN for GPU KV pages, and chunked prefill is preemptive OS time-slicing for Transformer batches—together they turn wasteful agent loops and jittery long prompts into smooth, high-utilization serving.**

---

## 1. The Engineering Problem

Chapter 27 solved *VRAM fragmentation* with PagedAttention and *GPU idling between completed requests* with continuous batching. Deploy that baseline stack to a real 2026 agentic workload, however, and two severe failure modes immediately break your latency SLOs and GPU budget.

First, **catastrophic prefix recomputation**. In multi-turn chat, coding agents, MCP tool-calling loops, and Tree-of-Thought search, consecutive requests share **80–95% identical prompt prefixes**:
- **Turn 1:** `[System Prompt + 30 MCP Tool Schemas (6K tok)] + User Msg 1`
- **Turn 2:** `[Exact same 6K tok] + User Msg 1 + Tool Call 1 + Obs 1`
- **Turn 15:** `[Exact same 18K tok history] + Latest Tool Output (400 tok)`

Without cross-request KV reuse, the serving engine frees KV pages the instant a turn finishes and burns hundreds of milliseconds recomputing identical attention states from token `0` on the next call. Your Time-To-First-Token (TTFT) grows linearly with agent depth, and GPU FLOPs evaporate on redundant work.

Second, **the Prefill Bubble (decode starvation)**. Continuous batching merges requests at iteration boundaries, but a single `16K–64K` prompt arriving mid-stream triggers a monolithic `300 ms–2 s` prefill forward pass. Every interactive user currently streaming tokens on that GPU freezes mid-sentence, turning smooth `25 ms` Inter-Token Latency (ITL) into ugly stutter spikes.

Modern serving engines—**vLLM v1**, **SGLang**, and **TensorRT-LLM**—eliminate both failure modes by default, kill Python CPU scheduling bubbles via 1-step-ahead async loops, and extend KV caching beyond GPU HBM into host DRAM and cluster-wide RDMA pools.

---

## 2. The Mental Model in One Picture

Keep two systems analogies locked in:
1. **Prefix Caching = Docker Layer / CDN Caching for KV Pages.** Identical leading token spans map to the exact same immutable physical KV pages in GPU HBM—zero recompute, with copy-on-write branching for divergent suffixes.
2. **Chunked Prefill = Preemptive OS Time-Slicing.** Slice massive prefills into fixed token budgets (`512–2,048` tokens) and piggyback active decode tokens into the *exact same* forward pass so no giant batch job ever starves interactive threads.

```text
  1. PREFIX CACHING (RADIX TREE / CONTENT-ADDRESSED KV LAYERS)
  ==================================================================
                         [ Root (Empty) ]
                                |
           "System + MCP Tools (6,000 tok)" [Pages 0..374]
                                v
                          [ Node A (ref=2) ]
                         /                  \
    "User 1 + Turn 1"   /                    \ "User 2 + Turn 1"
     [Pages 375..410]  /                      \ [Pages 411..440]
                      v                        v
               [ Leaf B (active) ]     [ Leaf C (ref=0, LRU) ]
               Skips 6,000 tok!        Evicted only on HBM full

  2. CHUNKED PREFILL + DECODE PIGGYBACKING (BUDGET = 1,024 TOK/STEP)
  ==================================================================
  Monolithic Prefill (Head-of-Line Blocking):
  |======== 16K Prefill (600ms) ========| [Dec] [Dec] [Dec]
   ^-- All active decode users frozen for 600ms (ITL spike!)

  Chunked Prefill (Preemptive Time-Slicing):
  Step 1: [Prefill 0..991    + 32 Decodes] -> smooth 28ms ITL
  Step 2: [Prefill 992..1983 + 32 Decodes] -> smooth 28ms ITL
  Step 3: [Prefill 1984..    + 32 Decodes] -> smooth 28ms ITL
  (32 decode tokens ride free on prefill's compute-bound GEMMs!)
```

Notice how cleanly both mechanisms compound: **Prefix Caching** erases `80–95%` of prefill tokens before scheduling even begins, and **Chunked Prefill** slices whatever uncached suffix remains so decode pacing never hitches.

---

## 3. How It Actually Works

### 3.1 Automatic Prefix Caching: RadixAttention vs. Block-Hash APC

In Chapter 27's naive PagedAttention, physical KV blocks return to the free pool the moment a sequence emits EOS. Prefix caching changes one core rule: **treat freed KV blocks as a live cache inside GPU HBM, and evict them lazily only when a new allocation requires VRAM.**

Two index designs dominate 2025–2026 serving engines:

**1. SGLang RadixAttention (Compressed Radix Tree)**
SGLang tracks all cached KV sequences in a **Radix Tree (compressed trie)** where every edge holds a variable-length slice of token IDs mapped to physical KV slots, alongside `ref_count` (active requests locking that edge) and `last_accessed` (for LRU eviction):
- **Prefix Match:** Walk from root matching the longest cached token sequence (`O(prefix_len)` CPU walk, sub-millisecond). Lock matched nodes (`ref_count += 1`) and skip prefill for every matched token.
- **Zero-Copy Insert & Split:** If a new branch diverges mid-edge (e.g., two agents share the first `4,012` tokens of a `4,096`-token edge), the engine splits the edge in `O(1)` CPU pointer updates—zero GPU tensor copying.
- **LRU Leaf Eviction:** When free HBM runs low, evict leaves with `ref_count == 0` in Least-Recently-Used order, recursing upward if a parent becomes an unreferenced leaf. Hot shared roots (system prompts, tool specs) naturally stay pinned while cold conversation tails recycle first.
- **Cache-Aware Scheduling (LPM):** Pure FCFS scheduling thrashes the cache when interleaved users hit different system prompts. SGLang's **Longest Prefix Match (LPM)** scheduler orders queued requests by deepest tree hit so sibling requests execute back-to-back before eviction—yielding **5×–10× TTFT drops** on agentic loops and Tree-of-Thought rollouts.

```text
  RADIX TREE MID-EDGE SPLIT (O(1) METADATA, ZERO GPU COPY)
  ==================================================================
  Before: [ Root ] --("System... Tool A: parse JSON")--> [ Leaf 1 ]
                       [KV Slots 0..4095]

  New req: "System... Tool A: run SQL" (diverges at tok 4,012)

  After:  [ Root ] --("System... Tool A: ")--> [ Internal ]
                       [KV Slots 0..4011]       /        \
                                 ("parse JSON")/          \("run SQL")
                                 [4012..4095] v            v [new]
                                         [ Leaf 1 ]    [ Leaf 2 ]
```

**2. vLLM Hash-Based Automatic Prefix Caching (APC)**
Rather than a tree, vLLM v1 indexes fixed-size PagedAttention blocks (default `16` tokens; `64` for MLA) in a flat `O(1)` dictionary (`BlockHashToBlockMap`). Every **full** block receives a content-addressed chained hash (SHA-256 or a fast collision-resistant hash wrapper):

```text
  Block 0 hash = SHA256(salt || extra_keys || tokens[0..15])
  Block 1 hash = SHA256(Block_0_hash       || tokens[16..31])
  Block k hash = SHA256(Block_{k-1}_hash   || tokens[16k..16k+15])
```

Chaining `parent_block_hash` enforces causal correctness: because self-attention KV states depend on *all* preceding tokens, identical text at different offsets must produce distinct hashes. `extra_keys` folds in multimodal image digests, LoRA adapter IDs, and tenant cache salts for strict isolation. Partial tail blocks (`< 16` tokens) remain unhashed until filled, and unreferenced full blocks sit on an `O(1)` doubly-linked LRU `FreeKVCacheBlockQueue` for lazy eviction.

| Dimension | SGLang RadixAttention | vLLM Block-Hash APC |
| :--- | :--- | :--- |
| **Index Structure** | Compressed Radix Tree | Flat chained-hash map |
| **Match Granularity** | Exact token (`1` tok) | Fixed block (`16`–`64` tok) |
| **Lookup Complexity** | Tree walk `O(L)` | Hash chain `O(L / B)` |
| **Eviction & Order** | Leaf LRU + LPM sorting | `O(1)` LRU free queue |

Both implementations run with near-zero CPU overhead in 2026 engines. RadixAttention hits down to the exact token boundary and naturally guides LPM batching; vLLM APC keeps scheduler state dead simple and maps `1:1` onto PagedAttention block tables (at most `15` trailing tokens recomputed per prefix).

**Worked Agent-Loop Math (10-Turn MCP Coding Agent):**
Suppose your agent starts with a `6,000`-token system prompt + MCP tool schemas, and each turn appends `500` new tokens (tool call + tool output):
- **Without Prefix Caching:** Turn 1 prefills `6,000` tok, Turn 2 prefills `6,500`, ..., Turn 10 prefills `10,500` → **`82,500` total prefilled tokens**.
- **With RadixAttention / APC:** Turn 1 prefills `6,000` tok; Turns 2–10 only prefill the `500`-token delta each → **`10,500` total prefilled tokens (`7.9×` fewer FLOPs)**.
- **Architecture bonus:** On **MLA** models (Chapter 6, e.g., DeepSeek-V3/R1), each cached slot holds a tiny compressed latent vector (`c_KV`), packing `~10×` more agent sessions into HBM before eviction. On **hybrid SSM/Transformer** models (Chapter 9), prefix caches must snapshot recurrent state vectors at block boundaries alongside KV pages.

### 3.2 Chunked Prefill: Piggybacking Decode on Prefill's Coattails

Recall Chapter 27's GPU roofline split:
- **Decode** runs at arithmetic intensity `~1–32` FLOPs/byte → **HBM-bandwidth bound** (Tensor Cores sit `>90%` idle waiting on model weights).
- **Prefill** runs at arithmetic intensity `~512–4,096+` FLOPs/byte → **compute-bound** (Tensor Cores saturated; weight loads amortized across all tokens).

Pioneered by **Sarathi-Serve** (Agrawal et al., 2024) and now enabled by default in **vLLM v1** and **SGLang**, **Chunked Prefill** exploits that idle Tensor Core headroom by co-scheduling sliced prefill chunks and active decode tokens in **one unified forward pass** capped at `B_max` (`max_num_batched_tokens`, typically `512–2,048`):

```text
  UNIFIED STEP TOKEN BUDGET (B_max = 2,048)
  ==================================================================
  1. Decode-first reservation (protects P99 ITL):
     Reserve 1 token per active decode stream (e.g., N_dec = 64)
     Remaining prefill budget: C_prefill = B_max - N_dec = 1,984

  2. Slice waiting uncached prefill(s) into <= C_prefill chunks:
     12,000 uncached tokens -> 7 chunks of <= 1,984 tokens

  3. Single fused forward pass:
     Linear QKV/FFN GEMMs see input [2,048, d_model]
     (One HBM weight read serves BOTH prefill AND all 64 decodes!)
     Fused ragged attention handles causal prefill + paged decode
```

**Worked Roofline Math (70B FP8 on 2× H100 TP=2):**
Each GPU holds `~35 GB` of weights on `3.35 TB/s` HBM3 (`~10.4 ms` minimum weight-stream time) with an FP8 ridge point around `~590` FLOPs/byte:
- **Pure Decode (`32` streams):** Arithmetic intensity `≈ 32` FLOPs/byte (`5.4%` of ridge point). The GPU spends `~10.5 ms` streaming weights while Tensor Cores nap.
- **Chunked Hybrid (`32` decodes + `1,024` prefill tokens = `1,056` tokens):** Arithmetic intensity jumps past the ridge point to `~1,056` FLOPs/byte. Step time increases only moderately (to `~18–22 ms`), retiring `1,024` prefill tokens *while advancing all `32` decode streams in the exact same weight pass*. Decode literally **rides free on prefill's coattails**, eliminating prefill bubbles and lifting cluster throughput simultaneously.

*The catch at ultra-long context:* Slicing a `32K` prompt into `16` chunks of `2K` re-reads the growing KV prefix across chunks (`1 + 2 + ... + 15` block reads of earlier KV pages). For `4K–32K` prompts, the huge decode throughput and ITL stability gains dwarf that KV-read tax; for `128K+` contexts, Chapter 29's Prefill/Decode disaggregation eliminates chunk re-reads altogether.

### 3.3 Async 1-Step-Ahead Scheduling & Engine Overhauls

Once FlashAttention-3/4, FlashMLA, and FP8/NVFP4 shrunk H100/B200 decode steps to `5–15 ms`, a surprising bottleneck surfaced: **Python CPU scheduling**. A synchronous `3 ms` scheduler loop between iterations leaves a `30,000 USD` GPU completely idle for **20–40% of wall-clock time**.

Every flagship 2025–2026 engine fixed this with **multiprocess isolation** and **asynchronous 1-step-ahead scheduling**:

```text
  SYNC LOOP (Legacy vLLM v0 — GPU Stalls Every Token):
  CPU: [Sched N]               [Sched N+1]               [Sched N+2]
  GPU:          [=== Step N ===]          [=== Step N+1 ===]
                ^-- 2-5ms idle bubble every iteration!

  ASYNC 1-STEP-AHEAD (vLLM v1 & SGLang Zero-Overhead):
  CPU: [Sched N][Sched N+1]      [Sched N+2]      [Sched N+3]
  GPU:          [=== Step N ===][=== Step N+1 ===][=== Step N+2 ===]
                ^-- CPU plans N+1 while GPU runs N (>95% GPU busy!)

  vLLM v1 ISOLATED MULTIPROCESS PIPELINE:
  [API Server] --ZMQ--> [Engine Core: Sched + KV] --IPC--> [GPUs]
  (HTTP/Tokenize)       (Unified token budget)            (Runners)
```

How the three production engines differentiate themselves in 2025–2026:
- **vLLM v1 Overhaul:** Replaced v0's monolithic process with decoupled **API Server**, **Engine Core**, and **GPU Worker** processes communicating over ZeroMQ. HTTP parsing, tokenization, and detokenization never stall the scheduler. Inside `Engine Core`, a **unified token-budget scheduler** removes separate prefill/decode codepaths, enables chunked prefill + zero-overhead APC by default, adds a multimodal **encoder cache** (so vision features survive chunked text prefills), and dispatches FlashAttention-3/4 and **FlashMLA** kernels seamlessly.
- **SGLang:** Pioneered the **zero-overhead CPU scheduler** (overlapping step `N+1` prep with step `N` GPU execution for `>95%` hardware utilization). Pairs **RadixAttention** with **Compressed FSM + Jump-Forward Decoding** (via XGrammar) and leads open-source **Wide-EP** serving for frontier MoE models (DeepSeek-V3/R1) via `DeepEP`, `DeepGEMM`, and Expert Load Balancing (EPLB).

```text
  SGLANG COMPRESSED FSM + JUMP-FORWARD DECODING (JSON TOOL CALL)
  ==================================================================
  Standard token-by-token:  { -> " -> tool -> " -> : -> "  (6 steps)
  Jump-Forward Decoding:    [ {"tool": " ] in 1 step -> model only
                            decodes free-choice value (e.g. "grep")
  (Deterministic schema spans skip autoregressive decode entirely!)
```

- **TensorRT-LLM (NVIDIA):** Executed a major 2025–2026 architecture shift—retiring the rigid, 40-minute offline `trtllm-build` / `convert_checkpoint.py` pipeline and making **native PyTorch the sole execution backend**. Teams now point `trtllm-serve` directly at Hugging Face weights while tapping Blackwell's **NVFP4** (`E2M1` 4-bit + FP8 block-16 scales) fused kernels—expanding KV cache capacity **3.3×–3.5× vs. BF16** (`~1.8×` vs. FP8)—plus `KVCacheManagerV2` priority-based prefix retention and fused offload codecs.

```python
# TensorRT-LLM (2025-2026 PyTorch backend — zero trtllm-build step)
from tensorrt_llm import LLM
from tensorrt_llm.llmapi import KvCacheConfig

llm = LLM(
    model="meta-llama/Llama-3.3-70B-Instruct",
    kv_cache_config=KvCacheConfig(
        dtype="nvfp4",            # 3.3x-3.5x KV capacity on B200
        enable_block_reuse=True,  # KVCacheManagerV2 prefix caching
    ),
)
```

### 3.4 Tiered KV Offloading: L1 HBM → L2 DRAM → L3 NVMe / RDMA

What happens when `10,000` concurrent multi-turn agents pause `30 seconds` waiting for user input or slow external APIs? Even an `8 × H200` node (`1.1 TB` HBM) fills up and evicts warm prefixes within minutes, forcing brutal full re-prefills the second users respond.

The 2025–2026 solution extends KV caching into a **3-tier memory hierarchy** orchestrated by **LMCache**, **SGLang HiCache**, **Mooncake Store**, and **NVIDIA NIXL**:

```text
  TIERED KV CACHE HIERARCHY (AGENTIC / LONG-CONTEXT SERVING)
  ==================================================================
  Tier | Medium               | Effective BW    | Capacity / Node
  -----+----------------------+-----------------+-------------------
  L1   | GPU HBM3e (Active)   | 3,350-8,000 GB/s| 80-192 GB / GPU
  L2   | Host Pinned DRAM     | 50 GB/s (PCIe5) | 1-4 TB / node
       | (or NVLink-C2C)      | 450 GB/s (C2C)  | (GH200 / GB200)
  L3   | Distributed RDMA     | 45-400 GB/s     | 100s TB / cluster
       | (Mooncake/NIXL/3FS)  | (IB / RoCEv2)   | (Cross-node pool)
       | Local NVMe (GDS)     | 6-14 GB/s       | 10-60 TB / node
```

**How offloading hides latency:** Modern offload managers run **asynchronous write-back** (copying newly computed KV blocks to L2 DRAM off the critical path while decode runs) and **layer-pipelined prefetch** (fetching Layer `k+1`'s KV pages over PCIe/RDMA while the GPU computes Layer `k`):

```text
  LAYER-PIPELINED KV PREFETCH (OVERLAPPING TRANSFER & COMPUTE)
  ==================================================================
  DMA / RDMA: [Fetch L0][Fetch L1][Fetch L2][Fetch L3] ...
  GPU Compute:          [Run L0  ][Run L1  ][Run L2  ][Run L3  ]
                        ^-- L1..L79 fetches hide behind GPU math!
```

**Concrete Speedup Math (70B GQA BF16, `~0.32 MB/tok` KV):**
For a `4,096`-token cached agent prefix (`1.31 GB` total KV):
- **Recompute on 4× H100 (TP=4):** `2 × 70B × 4,096 ≈ 573 TFLOPs` → `~290 ms` prefill.
- **Fetch from L2 Host DRAM (PCIe Gen5 @ `50 GB/s`):** `1.31 GB / 50 GB/s ≈ 26 ms` (**11× faster**; just `~3 ms` over Grace-Blackwell NVLink-C2C!).
- **Fetch from L3 Mooncake/NIXL over 400G RDMA (`45 GB/s`):** `~29 ms` (**10× faster**, and reusable by *any* GPU replica in the cluster!).

At the transport layer, **NVIDIA NIXL** provides a unified async point-to-point transfer engine spanning HBM, host DRAM, GPUDirect Storage (GDS), and RDMA NICs, while **Mooncake Store** pools underutilized DRAM and SSD across cluster nodes over InfiniBand/RoCEv2—powering both **LMCache** (for vLLM) and **SGLang HiCache**.

---

## 4. What Ships in Production (2025–2026)

Production clusters pair one **core serving engine** with an optional **hierarchical KV pool** once active sessions exceed GPU HBM:

| Stack Component | Prefix Cache & Scheduler | Killer 2025–2026 Edge | Best Fit |
| :--- | :--- | :--- | :--- |
| **vLLM v1** | Chained-hash APC + unified async core | Broadest model/LoRA ecosystem, FlashMLA, LMCache | Default fleet & multi-LoRA serving |
| **SGLang** | RadixAttention trie + zero-overhead 1-step | Jump-Forward JSON (XGrammar), HiCache, Wide-EP | Agent loops, strict schemas, DeepSeek MoE |
| **TensorRT-LLM** | `KVCacheManagerV2` + priority eviction | Native PyTorch (no build), Blackwell NVFP4 KV | Peak tokens/USD on H100/B200/GB200 |
| **LMCache / HiCache / NIXL** | L1 HBM → L2 DRAM → L3 RDMA/Mooncake | Zero-recompute cross-node session resume | 10K+ concurrent multi-turn agents & RAG |

**Practical engine selection & baseline knobs:**
- **vLLM v1:** Default starting point for most orgs. Prefix caching and chunked prefill are on by default; tune `--max-num-batched-tokens` (`1024–2048`) and attach **LMCache** via the KV connector API when L1 hit rates drop.
- **SGLang:** Reach for SGLang when agentic prefix branching, heavy JSON structured output, or DeepSeek-class Wide-EP MoE models dominate; enable `--enable-hierarchical-cache` (HiCache) backed by Mooncake/NIXL for multi-turn scale.
- **TensorRT-LLM:** Ideal on dedicated Hopper/Blackwell fleets where `KvCacheConfig(dtype="nvfp4")` and fused FP4/FP8 kernels unlock `1.8×–3.5×` larger in-VRAM KV capacity with zero offline build friction.

| Tuning Knob | vLLM v1 | SGLang | TensorRT-LLM |
| :--- | :--- | :--- | :--- |
| **Prefix Cache** | On by default (APC) | On by default (Radix) | `enable_block_reuse` |
| **Chunk Budget** | `max_num_batched_tokens` | `chunked_prefill_size` | `max_num_tokens` |
| **KV Precision** | `kv_cache_dtype=fp8` | `kv_cache_dtype=fp8` | `dtype=fp8` / `nvfp4` |
| **L2/L3 Offload** | LMCache KV connector | `--enable-hierarchical-cache` | `host_cache_size` / NIXL |

---

## 5. Trade-Offs & Production Gotchas

### 1. Dynamic Timestamps & UUIDs at Prompt Start Silently Kill 100% of Cache Hits
The #1 Senior SWE bug in production LLM apps. Prefix caching matches *strictly from token 0*. Injecting `Current time: 2026-04-12T14:03:22Z`, a per-request `trace_id`, or non-deterministically serialized JSON tool schemas at the top of your system prompt mutates Block 0's hash on every call—cratering hit rates from `90%` to `0%` with zero errors in your logs.
- **Fix:** Freeze static system instructions and canonically sorted tool schemas at index `0`; append timestamps, user state, and retrieved RAG chunks strictly at the tail of the prompt.

### 2. Round-Robin Load Balancers Shatter KV Cache Locality
Running 16 vLLM or SGLang replicas behind a naive round-robin or least-connections load balancer breaks prefix reuse across turns: Turn 1 warms Replica 3's HBM, Turn 2 hits Replica 11 (`0%` hit), and Turn 3 hits Replica 7 (`0%` hit).
- **Fix:** Horizontal scaling without **KV-aware / prefix-sticky routing** or a shared L3 RDMA pool actively destroys cache locality. *(Chapter 29 solves this directly with prefix-aware routers and Prefill/Decode disaggregation!)*

### 3. Mis-Tuning `max_num_batched_tokens` Trades TTFT Directly Against ITL
Set the chunk budget too small (`256`), and Tensor Cores under-saturate during prefill—slowing TTFT and cutting aggregate tokens/s. Set it too large (`16,384`), and you silently recreate monolithic prefill bubbles that blow up P99 ITL for every active decode user.
- **Fix:** Start at `1,024–2,048` on H100/B200 (`4,096` for throughput-first batch jobs) and sweep empirically against your P99 ITL SLO.

### 4. The KV Offloading Bandwidth Crossover (When Recompute Beats NVMe)
Offloading is *not* always faster than recomputing. For an **8B dense model** (`~0.13 MB/tok` BF16 KV), a `4K` prefix is `537 MB` and takes only `~35–65 ms` to recompute on 1× H100—whereas reading `537 MB` from a `6 GB/s` local NVMe drive takes `~90 ms` plus random I/O latency, **making NVMe slower than fresh GPU compute!**
- **Fix:** Always verify `KV_bytes / Link_BW < 2 · N_active · T / Effective_FLOPs`. L2 DRAM and 400G RDMA win almost everywhere; local NVMe only pays off for large dense models (`≥ 32B`) or deep contexts (`≥ 8K` tokens).

### 5. Multi-Tenant Cache Isolation & Timing Side Channels
Sharing an unsalted global prefix cache across untrusted tenants lets Tenant A probe whether Tenant B recently sent a sensitive prompt by measuring TTFT drops.
- **Fix:** Always mix `tenant_id` into block hash salts (or enforce tenant-scoped Radix namespaces) on multi-tenant inference APIs.

---

## 6. 60-Second Cheat Sheet

- **Prefix Caching = Content-Addressed KV Reuse:** Eliminates `80–95%` redundant prefill across multi-turn chat, MCP tool loops, and Tree-of-Thought (`5×–10×` TTFT reduction).
- **RadixAttention vs. Block-Hash APC:** SGLang uses a compressed Radix Tree with `ref_count`, LRU leaf eviction, and LPM scheduling (exact token-level branching); vLLM v1 uses `O(1)` chained SHA-256 block hashes over `16`-token pages + LRU free queue.
- **Chunked Prefill = Preemptive Time-Slicing:** Caps every iteration at `max_num_batched_tokens` (`512–2,048`) and piggybacks active decode tokens onto compute-bound prefill GEMMs—eliminating prefill bubbles and stabilizing P99 ITL.
- **Async 1-Step-Ahead Scheduling:** vLLM v1 (multiprocess ZMQ core) and SGLang (zero-overhead loop) plan batch `N+1` on CPU while the GPU runs batch `N`, erasing Python scheduler stalls.
- **2026 Engine Lineup:** **vLLM v1** (universal default), **SGLang** (RadixAttention + Jump-Forward JSON + Wide-EP), **TensorRT-LLM** (PyTorch-native, no `trtllm-build`, Blackwell NVFP4 KV).
- **Tiered KV Pools:** **LMCache**, **SGLang HiCache**, **Mooncake Store**, and **NVIDIA NIXL** spill cold KV across L1 HBM → L2 DRAM → L3 RDMA/NVMe—respect the `KV_bytes / BW < Recompute_Time` crossover.
- **App Engineer Golden Rule:** Keep system prompts and sorted tool schemas byte-identical at token `0`; push every dynamic timestamp, UUID, and RAG chunk to the end.

---

**Previous:** [27. KV Cache, Prefill vs. Decode & PagedAttention](27-kv-cache-prefill-decode-and-batching.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [29. Prefill/Decode Disaggregation (Dynamo, Mooncake) & Routing](29-prefill-decode-disaggregation-and-routing.md)
