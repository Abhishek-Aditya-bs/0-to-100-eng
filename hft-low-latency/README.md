# HFT & Low-Latency Engineering (Late 2026)

← [0-to-100-eng](../README.md)

6 concise, diagram-first chapters covering the trading and deterministic engineering stack above the OS kernel — FPGA tick-to-trade pipelines, wire-level market data protocols, limit order books & matching engines, sub-nanosecond White Rabbit clock sync, branchless C++, and zero-GC low-latency Java.

> **Companion foundation:** Linux caches, kernel bypass (`OpenOnload`/`ef_vi`/`XLIO`), Layer-1 switching, and OS tuning live in [OS Fundamentals](../os-fundamentals/README.md) (especially [Ch 02](../os-fundamentals/01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md), [Ch 15](../os-fundamentals/04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md), [Ch 19](../os-fundamentals/06-low-latency-labs-and-drills/19-hft-networking-wire-to-trade.md), and [Ch 20](../os-fundamentals/06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md)). This folder builds the application & silicon layer on top.

```text
  ┌───────────────────────────────────────────────────┐
  │ 06. Low-Latency Java: Aeron, Chronicle, Disruptor │
  ├───────────────────────────────────────────────────┤
  │ 05. Mechanical Sympathy & Branchless C++          │
  ├───────────────────────────────────────────────────┤
  │ 04. Clock Sync: White Rabbit & HW Timestamping    │
  ├───────────────────────────────────────────────────┤
  │ 03. Limit Order Book & Matching Engine            │
  ├───────────────────────────────────────────────────┤
  │ 02. Market Data Protocols: ITCH, OUCH & SBE       │
  ├───────────────────────────────────────────────────┤
  │ 01. FPGA Trading Pipelines                        │
  └───────────────────────────────────────────────────┘
```

### Chapters
- [01. FPGA Trading Pipelines](01-fpga-trading-pipelines.md)
- [02. Market Data Protocols: ITCH, OUCH & SBE](02-market-data-protocols-itch-ouch-sbe.md)
- [03. Limit Order Book & Matching Engine](03-limit-order-book-and-matching-engine.md)
- [04. Clock Sync: White Rabbit & Hardware Timestamping](04-clock-sync-white-rabbit-and-hw-timestamping.md)
- [05. Mechanical Sympathy & Branchless C++](05-mechanical-sympathy-and-branchless-cpp.md)
- [06. Low-Latency Java: Aeron, Chronicle & Disruptor](06-low-latency-java-aeron-chronicle-disruptor.md)
