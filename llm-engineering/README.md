# LLM Engineering — 0 to 100 Handbook (2026 Edition)

> **A cohesive, zero-fluff engineering handbook for Senior Software Engineers** — from tokens and Transformers to FP4 training, GRPO/DAPO reasoning, Blackwell/vLLM/SGLang inference, Context Engineering, MCP/A2A agents, Diffusion/World Models, and Mechanistic Interpretability.

Built from scratch for **fast, addictive, single-flow reading on both GitHub Mobile (iOS/Android) and Desktop**:
- **Zero raw LaTeX** — clean Unicode & monospace math that never breaks on GitHub Mobile.
- **Mobile-first ASCII diagrams** (`<= 70` chars wide) and compact `<= 4`-column trade-off tables.
- **Senior SWE mental models** — every chapter opens with the real engineering bottleneck, connects directly to systems/hardware reality, and reflects **2025–2026 frontier practice**.
- **Cross-linked with System Design** — pairs cleanly with [`system-design/09-ai-llm-rag-agentic-systems/`](../system-design/09-ai-llm-rag-agentic-systems) for full production HLD blueprints.

---

## Quick Reading Paths by Goal

| Goal | Recommended Sequence |
| :--- | :--- |
| **Full 0-to-100 Mastery** | Read straight through: `01` → `44` |
| **Inference & GPU Infra** | `03` → `06` → `08` → `15` → `23–30` |
| **Agents, RAG & AI Apps** | `01` → `03` → `10` → `20` → `31–35` → `44` |
| **Post-Training & Reasoning** | `05` → `16` → `18–22` → `35` → `40–42` |

---

## Roadmap Progress (`44 / 44` — 100% Complete ✅)

### 01. Foundations (`01–05` — 5/5 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 01 | [Tokenization & Embeddings](01-foundations/01-tokenization-and-embeddings.md) | ✅ Done |
| 02 | [From RNNs to Self-Attention](01-foundations/02-from-rnns-to-attention.md) | ✅ Done |
| 03 | [The Transformer Block End-to-End](01-foundations/03-the-transformer-block-end-to-end.md) | ✅ Done |
| 04 | [Positional Encoding & RoPE](01-foundations/04-positional-encoding-and-rope.md) | ✅ Done |
| 05 | [The Training Loop, Loss & Backprop](01-foundations/05-training-loop-loss-and-backprop.md) | ✅ Done |

### 02. Modern Architectures (`06–11` — 6/6 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 06 | [Attention Variants: MHA, MQA, GQA & MLA](02-modern-architectures/06-attention-variants-mha-gqa-mla.md) | ✅ Done |
| 07 | [Normalization, Activations & SwiGLU FFNs](02-modern-architectures/07-normalization-activations-and-ffn.md) | ✅ Done |
| 08 | [Mixture of Experts (MoE) at Frontier Scale](02-modern-architectures/08-mixture-of-experts-moe.md) | ✅ Done |
| 09 | [Long Context, Sparse & Hybrid Linear/SSM Attention](02-modern-architectures/09-long-context-sparse-and-hybrid-attention.md) | ✅ Done |
| 10 | [Decoding, Sampling & Structured Outputs](02-modern-architectures/10-decoding-sampling-and-structured-outputs.md) | ✅ Done |
| 11 | [Frontier Architecture Blueprints (2026) & Multimodal Omni](02-modern-architectures/11-frontier-architecture-blueprints-and-multimodal.md) | ✅ Done |

### 03. Pretraining & Fine-Tuning (`12–17` — 6/6 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 12 | [Pretraining Data, Mid-Training & Synthetic Flywheels](03-pretraining-and-finetuning/12-pretraining-data-midtraining-and-synthetic-data.md) | ✅ Done |
| 13 | [Optimizers (AdamW, Muon), LR Schedules & Stability](03-pretraining-and-finetuning/13-optimizers-lr-schedules-and-stability.md) | ✅ Done |
| 14 | [Mixed Precision, FP8 & FP4 Numerics](03-pretraining-and-finetuning/14-mixed-precision-fp8-and-fp4-numerics.md) | ✅ Done |
| 15 | [Post-Training Quantization (AWQ, GPTQ, FP8/FP4)](03-pretraining-and-finetuning/15-post-training-quantization.md) | ✅ Done |
| 16 | [SFT, On-Policy Distillation & PEFT (LoRA / QLoRA)](03-pretraining-and-finetuning/16-sft-distillation-and-peft-lora.md) | ✅ Done |
| 17 | [Distributed Training at Scale (ZeRO, FSDP2, Checkpointing)](03-pretraining-and-finetuning/17-distributed-training-at-scale.md) | ✅ Done |

### 04. Alignment & Reasoning (`18–22` — 5/5 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 18 | [RLHF, Reward Modeling & PPO](04-alignment-and-reasoning/18-rlhf-reward-models-and-ppo.md) | ✅ Done |
| 19 | [Offline Preference Optimization (DPO, SimPO, KTO)](04-alignment-and-reasoning/19-preference-optimization-dpo-and-beyond.md) | ✅ Done |
| 20 | [Test-Time Compute & Reasoning Models](04-alignment-and-reasoning/20-test-time-compute-and-reasoning-models.md) | ✅ Done |
| 21 | [RLVR, GRPO, DAPO, GSPO & Frontier Post-Training](04-alignment-and-reasoning/21-rlvr-grpo-dapo-and-frontier-post-training.md) | ✅ Done |
| 22 | [Agentic RL & Tool-Integrated Reasoning](04-alignment-and-reasoning/22-agentic-rl-and-tool-integrated-reasoning.md) | ✅ Done |

### 05. GPU Systems & Parallelism (`23–26` — 4/4 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 23 | [GPU Architecture, HBM/SRAM & Hopper → Blackwell → Rubin](05-gpu-systems-and-parallelism/23-gpu-architecture-and-memory-hierarchy.md) | ✅ Done |
| 24 | [Custom Kernels, Triton & FlashAttention-2/3/4](05-gpu-systems-and-parallelism/24-custom-kernels-triton-and-flashattention.md) | ✅ Done |
| 25 | [5D Parallelism (DP, TP, PP, CP, Wide-EP) & Collectives](05-gpu-systems-and-parallelism/25-parallelism-5d-dp-tp-pp-cp-ep.md) | ✅ Done |
| 26 | [Scaling Laws & Compute Unit Economics](05-gpu-systems-and-parallelism/26-scaling-laws-and-compute-economics.md) | ✅ Done |

### 06. Inference & Serving (`27–30` — 4/4 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 27 | [KV Cache, Prefill vs. Decode & PagedAttention](06-inference-and-serving/27-kv-cache-prefill-decode-and-batching.md) | ✅ Done |
| 28 | [Prefix Caching (RadixAttention), Chunked Prefill & Engines](06-inference-and-serving/28-prefix-caching-chunked-prefill-and-engines.md) | ✅ Done |
| 29 | [Prefill/Decode Disaggregation (Dynamo, Mooncake) & Routing](06-inference-and-serving/29-prefill-decode-disaggregation-and-routing.md) | ✅ Done |
| 30 | [Speculative Decoding (Medusa, EAGLE-3), MTP & dLLMs](06-inference-and-serving/30-speculative-decoding-and-parallel-generation.md) | ✅ Done |

### 07. RAG, Agents & Context Engineering (`31–35` — 5/5 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 31 | [Modern RAG, Hybrid Search, ColBERT & GraphRAG](07-rag-agents-and-context-engineering/31-modern-rag-hybrid-search-and-late-interaction.md) | ✅ Done |
| 32 | [Agent Architectures, Tool Use & Execution Harnesses](07-rag-agents-and-context-engineering/32-agent-architectures-tool-use-and-harnesses.md) | ✅ Done |
| 33 | [Context Engineering, Compaction & Memory Systems](07-rag-agents-and-context-engineering/33-context-engineering-and-memory-systems.md) | ✅ Done |
| 34 | [Agent Protocols: MCP (Streamable HTTP), A2A & Agent Skills](07-rag-agents-and-context-engineering/34-agent-protocols-mcp-a2a-and-skills.md) | ✅ Done |
| 35 | [LLM & Agent Evaluation (Benchmarks, Judges & Traces)](07-rag-agents-and-context-engineering/35-llm-and-agent-evaluation.md) | ✅ Done |

### 08. Diffusion, Vision & World Models (`36–39` — 4/4 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 36 | [Diffusion & Score Matching Intuition](08-diffusion-vision-and-world-models/36-diffusion-and-score-matching-intuition.md) | ✅ Done |
| 37 | [Flow Matching & Rectified Flows](08-diffusion-vision-and-world-models/37-flow-matching-and-rectified-flows.md) | ✅ Done |
| 38 | [Vision Backbones: VAE, CLIP/SigLIP, DiT & MMDiT](08-diffusion-vision-and-world-models/38-vision-architectures-vae-clip-dit-and-guidance.md) | ✅ Done |
| 39 | [Video Generation & Interactive World Models](08-diffusion-vision-and-world-models/39-video-generation-and-world-models.md) | ✅ Done |

### 09. Deep RL Foundations (`40–42` — 3/3 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 40 | [MDPs, Imitation Learning & Policy Gradients](09-deep-rl-foundations/40-mdps-imitation-and-policy-gradients.md) | ✅ Done |
| 41 | [Actor-Critic, PPO & Q-Learning](09-deep-rl-foundations/41-actor-critic-ppo-and-q-learning.md) | ✅ Done |
| 42 | [Offline RL, Reward Learning & Exploration](09-deep-rl-foundations/42-offline-rl-reward-learning-and-exploration.md) | ✅ Done |

### 10. Interpretability & Safety (`43–44` — 2/2 ✅)
| # | Chapter | Status |
| :---: | :--- | :---: |
| 43 | [Mechanistic Interpretability, SAEs & Attribution Graphs](10-interpretability-and-safety/43-mechanistic-interpretability-circuits-and-saes.md) | ✅ Done |
| 44 | [AI Safety, Alignment Failure Modes & Agentic Security](10-interpretability-and-safety/44-ai-safety-alignment-failure-modes-and-agent-security.md) | ✅ Done |

---

## Companion System Design Blueprints

Already published in [`system-design/09-ai-llm-rag-agentic-systems/`](../system-design/09-ai-llm-rag-agentic-systems):
- [84. Production ChatGPT / Enterprise LLM Q&A Platform](../system-design/09-ai-llm-rag-agentic-systems/84-production-chatgpt-enterprise-llm-qa-platform.md)
- [85. Permission-Aware Enterprise RAG Knowledge Search](../system-design/09-ai-llm-rag-agentic-systems/85-permission-aware-enterprise-rag-knowledge-search.md)
- [87. Autonomous Agentic Customer Support & Orchestration](../system-design/09-ai-llm-rag-agentic-systems/87-autonomous-agentic-customer-support-refunds-orchestration.md)
- [91. LLM Inference Serving, Continuous Batching & KV Cache](../system-design/09-ai-llm-rag-agentic-systems/91-llm-inference-serving-continuous-batching-kv-cache.md)
- [93. Multi-Tenant Enterprise Copilot & Long-Document Citations](../system-design/09-ai-llm-rag-agentic-systems/93-multi-tenant-enterprise-copilot-long-document-citations.md)
