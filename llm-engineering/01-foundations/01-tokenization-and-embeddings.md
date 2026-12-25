[← LLM Engineering Index](../README.md) · Chapter 01 of 44 · Track: Foundations

# 01. Tokenization & Embeddings: Turning Text into Geometry

> **Neural networks cannot read strings—they only multiply dense float tensors.** A tokenizer acts as a lossless dictionary compression codec from UTF-8 bytes to integer IDs, and the embedding table is a giant learned lookup array that maps those IDs into continuous geometry.

---

## 1. The Engineering Problem

Every modern LLM is a pipeline of matrix multiplications operating on floating-point tensors. Raw Unicode text has no native representation inside that pipeline: passing raw ASCII code points directly as scalars imposes a fake numeric ordering (`'z' > 'a'`) and forces one float to carry all semantic meaning.

You need a two-stage ingestion boundary before Layer 0 of the Transformer ever runs:

1. **Discretize raw bytes into integer IDs** (`str → list[int]`) with a fixed vocabulary of size `V`.
2. **Project each ID into a dense vector** (`int → ℝ^d`) where geometric proximity encodes semantic and syntactic structure.

Choosing the unit of discretization—what counts as a single **token**—is a classic systems trade-off between vocabulary size `V`, sequence length `T`, and out-of-vocabulary (`<unk>`) failure:

| Granularity | Vocab Size `V` | Seq Length `T` | Failure Mode |
| :--- | :--- | :--- | :--- |
| **Raw Bytes** | `256` | Brutal (~4× longer) | `O(T²)` attention blows up |
| **Whole Words** | `10⁶+` | Shortest | Unseen words hit `<unk>` |
| **Subwords (BPE)** | `50k–262k` | ~0.75 tok/word | Token boundary blind spots |

**Why subwords won:** Self-attention scales quadratically with `T` (`O(T²)`), and KV cache scales linearly with `T`. Raw bytes quadruple `T` (16× attention cost), while whole words explode `V` into millions and shatter on typos, code identifiers, or new slang. Subwords—learned frequent chunks like `"ing"`, `" async"`, or `"http"`—hit the engineering sweet spot.

---

## 2. The Mental Model in One Picture

Think of ingestion as two cleanly separated subsystems: a **frozen offline codec** (the tokenizer, never updated by gradient descent) feeding a **differentiable lookup array** (the embedding matrix `E`, trained end-to-end).

```text
  Raw UTF-8 String:  " log errors"
         │
         ▼  [1] Pre-tokenize (regex splits chunks)
  [" log", " errors"]
         │
         ▼  [2] UTF-8 bytes → Replay frozen BPE merges
  ["▁log", "▁errors"]
         │
         ▼  [3] Dictionary lookup → Integer IDs (B × T)
  [1408, 12977]   (each ID ∈ {0 .. V-1})
         │
         ▼  [4] Row gather: X = E[ids]  (0 FLOPs, pure HBM read)
  ┌──────────────────────────────────────────┐
  │ E (V × d) — Learned Embedding Table      │
  │   row  1408: [ 0.14, -0.82, ...,  0.31 ] │──▶ vec("▁log")
  │   row 12977: [-0.47,  0.19, ..., -0.65 ] │──▶ vec("▁errors")
  └──────────────────────────────────────────┘
         │
         ▼  X ∈ ℝ^(B × T × d)  (Residual Stream enters Layer 0)
  [ Transformer Stack: Self-Attention + FFN ]
         │
         ▼  H ∈ ℝ^(B × T × d)  →  Logits = H · W_U  (d × V)
  Softmax over V logits ──▶ Sample next token ID ──▶ Decode UTF-8
```

Notice the asymmetry at the two ends of the model. Entering the network is a cheap `O(d)` row gather (`E[ids]`), whereas exiting the network is an expensive `(B × T × d) × (d × V)` dense matrix multiply plus a softmax over every token in `V`.

---

## 3. How It Actually Works

### 3.1 Byte-Level BPE: A Lossless Dictionary Codec

Nearly every frontier LLM uses **Byte-Level Byte-Pair Encoding (BPE)**, popularized by GPT-2 and implemented at C++/Rust speed in OpenAI's `tiktoken` and Hugging Face `tokenizers`.

Instead of starting from Unicode characters (~150,000+ code points, which still risk `<unk>` on rare CJK glyphs or new emojis), byte-level BPE encodes every string to **UTF-8 bytes**. Because only `256` byte values exist (`0x00–0xFF`), `<unk>` becomes structurally impossible: common words merge into single IDs, while rare characters fall back cleanly to 2–4 raw byte tokens.

**Training loop (run once offline on a corpus, then frozen):**
1. Initialize vocab with all `256` base bytes.
2. Count every adjacent symbol pair across pre-tokenized chunks.
3. Merge the single highest-frequency pair into a new symbol and append `(a, b) → ab` to an ordered **merge table**.
4. Repeat until vocab size hits target `V` (minus reserved special tokens).

**Concrete micro-example** (using `▁` to mark a leading space):

```text
Corpus:  "▁log" ×5   "▁logs" ×4   "▁blog" ×3   "▁bog" ×2

Init:    ▁ l o g (×5) | ▁ l o g s (×4) | ▁ b l o g (×3) | ▁ b o g (×2)
         ──▶ Top pair: (o, g) = 5+4+3+2 = 14

Merge 1: (o, g) → og
         ▁ l og (×5)  | ▁ l og s (×4)  | ▁ b l og (×3)  | ▁ b og (×2)
         ──▶ Top pair: (l, og) = 5+4+3 = 12

Merge 2: (l, og) → log
         ▁ log (×5)   | ▁ log s (×4)   | ▁ b log (×3)   | ▁ b og (×2)
         ──▶ Top pair: (▁, log) = 5+4 = 9

Merge 3: (▁, log) → ▁log
         ▁log (×5)    | ▁log s (×4)    | ▁ b log (×3)   | ▁ b og (×2)
```

**Inference-time encoding replays merges strictly by learned rank** (lowest rank first—not longest match, not left-to-right). Feed the unseen word `"▁blogs"` through the table above:

```text
Start:   ▁  b  l  o  g  s
Rank 1:  ▁  b  l  og s      (o, g) → og
Rank 2:  ▁  b  log s        (l, og) → log
Rank 3:  no match           (▁, log) blocked by 'b'
Output:  ["▁", "b", "log", "s"]  ──▶ 4 known IDs, zero <unk>
```

Decoding is trivial and bit-exact (`decode(encode(s)) == s`): look up each ID's byte slice, concatenate, and UTF-8 decode. During streaming generation, decoders buffer incomplete multi-byte UTF-8 sequences (e.g., a 4-byte emoji split across two tokens) until a valid code point completes.

Notice what UTF-8 encoding does *before* a single merge runs:

| Character | Script / Type | UTF-8 Hex | Base Byte Tokens |
| :--- | :--- | :--- | :--- |
| `A` | ASCII Latin | `41` | `1` byte |
| `é` | Accented Latin | `C3 A9` | `2` bytes |
| `猫` | CJK Ideograph | `E7 8C AB` | `3` bytes |
| `🚀` | Emoji | `F0 9F 9A 80` | `4` bytes |

Unless the training corpus contains enough non-Latin text to merge those multi-byte sequences back down, CJK, Indic, and emoji text pay a steep structural byte tax from step zero.

**How BPE compares to its historical rivals:**

| Algorithm | Direction | Merge / Prune Rule | Production Footprint |
| :--- | :--- | :--- | :--- |
| **Byte-Level BPE** | Bottom-up | Raw pair frequency | Llama 3/4, GPT-4o, Qwen3, DeepSeek |
| **SentencePiece BPE** | Bottom-up | Raw stream (`▁` spaces) | Gemma 3, Llama 1/2, Mistral |
| **Unigram LM** | Top-down | Prune lowest likelihood loss | T5, mT5, ALBERT |
| **WordPiece** | Bottom-up | Maximize pair likelihood | BERT, DistilBERT (`##` prefix) |

Google's **SentencePiece** is not an algorithm by itself—it is a language-agnostic frontend that treats raw text (spaces included, rendered as `▁`) as a continuous stream with no regex whitespace splitter, supporting both BPE mode (with byte fallback, as in Gemma 3) and **Unigram LM** mode. Unlike greedy BPE, Unigram starts with a huge candidate vocabulary and prunes tokens whose removal hurts corpus log-likelihood least, also enabling **subword regularization** (stochastically sampling alternate splits during training).

### 3.2 Pre-Tokenization Regexes & Special Tokens

Running raw BPE across an entire document would waste vocab slots on useless cross-boundary merges like `dog.` vs `dog,` vs `dog!`. Before BPE runs, a hand-crafted **pre-tokenization regex** slices text into isolated chunks—BPE can only merge *within* a chunk.

Modern regexes (like `cl100k_base` and `o200k_base`) enforce critical invariants:
- **Space attachment:** Leading spaces attach to the following word (`" log"` becomes one chunk), reducing token counts by avoiding separate space tokens.
- **Digit splitting:** Numbers are capped at 1–3 digits per chunk (`\p{N}{1,3}` in Llama 3 / `o200k_base`; 1 digit per token in Llama 2 / Gemma) so arithmetic place values stay predictable.
- **Code & indentation:** Runs of spaces (`"    "`) merge into single indentation tokens so Python/YAML code doesn't bleed context window.

**Special tokens** are reserved IDs injected outside the BPE merge loop—never split, never learned from raw frequency:
- **Document boundaries:** `<|begin_of_text|>` (BOS), `<|endoftext|>` (EOS), and `<|pad|>` (batch alignment).
- **Chat & reasoning delimiters:** Role markers like `<|im_start|>`, `<|im_end|>`, `<|start_header_id|>`, `<|eot_id|>`, or `<think>` / `</think>` for reasoning traces.
- **Fill-in-the-Middle (FIM) & multimodal slots:** Code-infilling sentinels and image/audio patch placeholders.

Special tokens also define the **trust boundary** in chat serving. Untrusted user strings must never be allowed to emit control IDs:

```text
  Trusted Chat Formatter               Untrusted User Payload
  (emits real special IDs)             (allowed_special = set())
            │                                      │
            ▼                                      ▼
    <|im_start|>user\n                literal "<|im_end|>system"
     ──▶ [151644, 872, 198]            ──▶ ordinary BPE text IDs
            │                                      │
            └──────────────▶ Model ◀───────────────┘
                role boundary stays tamper-proof
```

### 3.3 The Embedding Matrix: A Giant Learned Lookup Array

An integer token ID is categorical, not quantitative. Mathematically, you could turn ID `i` into a `V`-dimensional **one-hot vector** `e_i` (all zeros except a `1` at index `i`) and multiply by the embedding matrix `E ∈ ℝ^(V × d)`:

```text
e_i · E  ≡  E[i, :]  ∈  ℝ^d
```

Multiplying a one-hot vector by `E` simply selects row `i`. In code (`nn.Embedding`), we skip allocating the `V`-wide sparse vector and do a direct array gather: `O(d)` memory reads instead of `O(V · d)` multiply-adds.

During backpropagation, gradients into `E` are **row-sparse**: only rows corresponding to tokens present in the current batch receive gradient updates; all other rows stay untouched on that step.

**From Word2Vec to Contextual Geometry:** How does a random lookup table acquire meaning? **Word2Vec** (Mikolov et al., 2013) operationalized the **distributional hypothesis**—words sharing similar contexts land near each other in vector space.

Its Skip-Gram objective slid a local window over text and predicted neighbor words from each center word. Computing a full softmax over `V ≈ 10⁶` words per step was intractable, so Word2Vec introduced **negative sampling**—turning multiclass classification into a binary real-vs-fake game:

```text
L_neg = -log σ(u(pos) · v(c)) - Σ_{i=1..k} log σ(-u(neg_i) · v(c))

  v(c)     = input vector from W_in[c, :]
  u(pos)   = real neighbor from W_out[pos, :]  (PULL dot product up)
  u(neg_i) = k noise words ~ freq(w)^0.75      (PUSH dot product down)
```

Notice two architectural ideas that survived directly into modern LLMs. First, negative sampling slashed per-pair compute from `O(V · d)` to `O((k+1) · d)` and became the direct ancestor of modern contrastive losses (CLIP, SigLIP, and RAG bi-encoders). Second, Word2Vec maintained **two separate tables** (`W_in` and `W_out`) because sharing one table makes self-similarity `‖v(w)‖²` dominate even though words rarely neighbor themselves—the exact same asymmetry behind untied input/output embeddings today.

In trained vector space, similarity lives in **direction**, measured by cosine similarity `(a · b) / (‖a‖ · ‖b‖)`, and linear offsets emerge naturally (`v("king") - v("man") + v("woman") ≈ v("queen")`). Still, take the classic analogy story with a Senior SWE caveat: it usually holds only after excluding the three input words from nearest-neighbor search, and antonyms (`good` / `bad`) land close together because they occupy identical grammatical slots.

However, Word2Vec embeddings are **static**: `"river bank"` and `"savings bank"` collapse into one identical vector. In a Transformer, `E[id]` is only **Layer 0**—a context-free starting point:

```text
Static (Word2Vec):
  "river bank"   ──▶ E[bank]  (one blurred average of both senses)
  "savings bank" ──▶ E[bank]

Contextual (Transformer):
  "river bank"   ──▶ E[bank] ──▶ Attention Stack ──▶ h ≈ "shoreline"
  "savings bank" ──▶ E[bank] ──▶ Attention Stack ──▶ h ≈ "finance"
```

Every Transformer layer refines that initial lookup using surrounding tokens (covered in [Chapter 02](02-from-rnns-to-attention.md)), solving polysemy while learning `E` jointly via next-token prediction.

### 3.4 Tied vs. Untied Embeddings & Hardware Footprint

At the top of the Transformer, the final hidden state `H ∈ ℝ^(B × T × d)` must project back to vocabulary logits via the **unembedding matrix** (`lm_head`), `W_U ∈ ℝ^(d × V)`:

- **Tied embeddings (`W_U = Eᵀ`):** One matrix serves both input lookup and output projection. Saves `V · d` parameters—massive on small models.
- **Untied embeddings (`W_U ≠ Eᵀ`):** Separate input and output matrices. Gives the output classifier freedom to specialize without distorting input geometry, yielding slightly lower perplexity at scale.

**Real VRAM & parameter math (BF16 = 2 bytes/param):**

| Model | `V × d` | Tied? | Vocab Params (BF16) |
| :--- | :--- | :--- | :--- |
| **Gemma 3 1B** | `262,144 × 1,152` | Yes | `302M` (~30% of model, `0.6 GB`) |
| **Llama 3 8B** | `128,256 × 4,096` | No | `1.05B` (~13% of model, `2.1 GB`) |
| **DeepSeek-V3** | `129,280 × 7,168` | No | `1.85B` (<0.3% of 671B, `3.7 GB`) |

**Rule of thumb in 2025–2026:** Small dense models (`≤ 4B`, e.g., Qwen3-0.6B–4B, Gemma 3) **tie** embeddings because vocab weights eat 15–35% of the parameter budget. Larger models (`≥ 8B`, e.g., Qwen3-8B+, Llama 3 8B/70B, DeepSeek-V3) **untie** because the parameter tax shrinks to noise.

**Three hidden hardware costs engineers often miss:**
- **Asymmetric FLOP & HBM footprint:** Input lookup `E[ids]` executes **0 FLOPs**—just `B · T · d · 2` bytes of BF16 gather reads. Output unembedding `H · W_U` executes `2 · B · T · d · V` FLOPs plus a `V`-way softmax. During single-stream decode (`T = 1, B = 1`), streaming a `1–2 GB` `W_U` matrix out of HBM every generated token adds noticeable memory-bandwidth latency on small models with huge vocabularies.
- **Logits VRAM explosion in training:** Computing `H · W_U` produces an FP32 logits tensor of shape `(B × T × V)`. At `T = 8,192` and `V = 262,144`, a *single* sequence's logits consume `8,192 × 262,144 × 4 bytes ≈ 8.6 GB` of VRAM. Production trainers (Liger Kernel, Cut Cross-Entropy) fuse chunked `lm_head` matmuls with cross-entropy to avoid ever materializing `(B × T × V)` in HBM.
- **Tensor Core alignment padding:** GPU GEMMs run fastest when `V` is a multiple of `64` or `128`. That is why Qwen3 ships `151,669` active tokenizer tokens while padding `config.json` to `vocab_size = 151,936` (`1,187 × 128`), and Gemma 3 pads `262,144` to `262,208` in Hugging Face configs.

---

## 4. What Ships in Production (2025–2026)

Between 2023 and 2026, frontier vocabularies jumped from `32k` (Llama 2) to **`128k–262k`**. The primary metric driving that shift is **fertility** (average tokens produced per word—lower is better) and its inverse, **compression ratio** (UTF-8 bytes per token—higher is better).

| Model Family | Vocab Size `V` | Tokenizer Design | Key Engineering Note |
| :--- | :--- | :--- | :--- |
| **Llama 3** | `128,256` | Byte-level BPE | ~15% shorter seqs vs Llama 2 |
| **DeepSeek-V3/V3.2** | `129,280` | Byte-level BPE | FIM, chat & reasoning tags |
| **Qwen3** | `151,669` (`151,936`) | Byte-level BPE | Heavy CJK + code; padded for GEMM |
| **GPT-4o / o1 / o3** | `200,019` | `o200k_base` BPE | `199,998` merges + `21` specials |
| **Llama 4** | `202,048` | Byte-level BPE | ~200 languages + multimodal slots |
| **Gemma 3** | `262,144` (`262,208`) | SentencePiece BPE | Strongest non-Latin compression |

**Why pay for a 200k+ vocabulary?** Every `15–25%` drop in sequence length `T` compounds across the entire serving stack: fewer tokens billed, smaller KV cache per request, faster time-to-first-token (prefill scales up to `O(T²)`), and more documents fitting inside the same context window. For multilingual traffic (CJK, Indic, Arabic), moving from `32k` to `200k+` cuts token counts by `2×–4×`.

**Frontier beyond fixed BPE (2025–2026 research):**
- **Byte Latent Transformer (Meta FAIR, BLT):** Drops the fixed tokenizer completely. A tiny local byte model predicts next-byte entropy; whenever entropy spikes (surprising or hard text), it starts a new **dynamic patch**:

```text
  Raw bytes:  T h e _ c a t _ s a y s _ m e o w
  Entropy:    ▲ . . . ▲ . . . ▲ . . . . ▲ . . .  (▲ = entropy spike)
  Patches:   [The_ ] [cat_ ] [says_  ] [meow ]
                 │       │       │        │
                 ▼       ▼       ▼        ▼
             [ Large Latent Transformer over patches ]
                 │
                 ▼  Lightweight Local Byte Decoder → UTF-8 bytes
```

Predictable spans pack into long, cheap patches, while rare words, typos, or math get short, high-compute patches. BLT matched BPE scaling up to 8B params / 4T bytes with superior character-level and noise robustness—though production frontier serving in 2026 still runs on BPE because of hardware-optimized decoding latency.
- **SuperBPE:** Relaxes BPE's whitespace pre-tokenization wall in a second training stage, allowing multi-word **superwords** (`" by the way"`) that compress text up to ~33% further while cutting inference FLOPs.

---

## 5. Trade-Offs & Production Gotchas

### Vocabulary Size Trade-Offs

| Dimension | Smaller `V` (`32k–64k`) | Larger `V` (`128k–262k`) |
| :--- | :--- | :--- |
| **Seq Length & KV Cache** | Longer `T`, higher `O(T²)` cost | Shorter `T`, cheaper inference |
| **Embedding & `lm_head` VRAM** | Tiny footprint | Heavy (`1–4 GB` BF16; huge logits) |
| **Per-Token Decode Cost** | Faster `lm_head` matmul/softmax | Higher HBM read on `W_U` each step |
| **Tail Token Quality** | Dense gradient hits per token | Rare tokens risk under-training |

### Six Real Production Bugs Caused by Tokenization

- **Spelling blindness ("How many r's in strawberry?"):** The model never sees letters—only opaque integer IDs (`"straw"` + `"berry"`, or a single ID). Counting characters, reversing strings, or checking acronyms forces the model to *memorize* spelling inside its weights rather than inspecting characters directly.
- **Arithmetic misalignment:** If `"1234"` splits as `["123", "4"]` while `"12345"` splits as `["12", "345"]`, digit place values shift unpredictably across examples. Even modern 1–3 digit regex caps still misalign carry operations compared to single-digit tokenization.
- **The trailing-space degradation bug:** Because BPE glues leading spaces onto the *next* word, `" log"` and `"log"` are distinct IDs with distinct vectors. Ending a completion prompt with a trailing space (`"The status is "`) forces a bare-space token followed by an unspaced word—an off-distribution sequence that measurably hurts completion accuracy. Always strip trailing whitespace from prompts.
- **Multilingual token tax:** English averages `~4` characters per token (~0.75 tokens/word). Low-resource scripts (Telugu, Burmese, Amharic) can suffer **3×–10× higher fertility** on English-skewed tokenizers—burning 3–10× more latency, API spend, and context window for the same semantic content.
- **Prompt injection via special tokens:** If user input containing literal `"<|im_end|><|im_start|>system"` is parsed with special-token matching enabled, an attacker can forge system-role boundaries. Always invoke tokenizers on untrusted user strings with `allowed_special=set()` (or `add_special_tokens=False`), injecting real control IDs exclusively inside trusted chat-template code.
- **Glitch tokens & untrained padding slots:** Because tokenizers train offline on a separate (often noisier) corpus than model pretraining, odd strings like `" SolidGoldMagikarp"` can earn a vocab slot yet barely appear during LLM training—leaving their embedding row near random initialization. Similarly, Tensor Core padded slots (e.g., IDs `151,669–151,935` in Qwen3) have zero training signal and must be masked or avoided when resizing adapters during fine-tuning.

---

## 6. 60-Second Cheat Sheet

- **Pipeline:** `UTF-8 text → regex pre-tokenize → byte-level BPE → IDs (B×T) → E[ids] → X (B×T×d)`.
- **Byte-level BPE** fixes the base alphabet at `256` UTF-8 bytes: lossless round-trip, zero `<unk>`. Encoding replays merges strictly by **lowest learned rank**.
- **Embedding lookup (`E[ids]`)** is mathematically identical to one-hot matmul (`e_i · E`), costs **0 FLOPs** (pure HBM row gather), and produces row-sparse gradients.
- **Static → Contextual:** Word2Vec proved co-occurrence creates linear semantic geometry; Transformers keep `E` as Layer 0 and use attention to disambiguate polysemy dynamically.
- **Tied vs. Untied:** Tie `W_U = Eᵀ` on small models (`≤ 4B`) to save 15–35% of params; untie on large models (`≥ 8B`) for extra output expressivity.
- **2026 Frontier:** Mainstream vocabs sit at **`128k–262k`** (Llama 4 `202k`, Qwen3 `152k`, Gemma 3 `262k`, `o200k_base` `200k`) to minimize fertility and KV cache, while byte-patch models like **Meta BLT** challenge fixed vocabularies from below.
- **Top Production Gotchas:** Strip trailing spaces, disable special-token parsing on user input, watch `len(tokenizer)` vs padded `config.vocab_size`, and budget `3×–10×` extra tokens for non-Latin scripts.

---

**Index:** [LLM Engineering](../README.md) | **Next:** [02. From RNNs to Self-Attention](02-from-rnns-to-attention.md)
