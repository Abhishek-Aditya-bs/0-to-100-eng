[← HFT & Low-Latency Index](README.md) · Chapter 01 of 06

# 01. FPGA Trading Pipelines

> **FPGAs do not win electronic trading because they have faster clocks than CPUs—they run 8–10× slower. They win because spatial silicon delivers zero-jitter determinism (`p50 = p99.999`) and cut-through wire parsing that starts transmitting an order before the inbound packet has finished arriving.**

## 1. The Engineering Problem

Electronic exchanges match orders using strict price-time priority: at the same price level, the first order to arrive trades first (see [Ch 03](03-limit-order-book-and-matching-engine.md)). Many High-Frequency Trading (HFT) strategies reduce to spotting a stale quote or a liquidity sweep on a public market-data feed and reacting before anyone else.

In a winner-take-all race, second place earns zero—or worse, suffers **adverse selection**, getting filled only on trades the faster winner deliberately left behind. Light travels ~30 cm per nanosecond in vacuum (~20.5 cm/ns in glass fiber), so a 5 ns loss is a lost trade.

A general-purpose CPU cannot guarantee nanosecond repeatability because everything that makes it fast on average—speculative execution, caches, branch predictors, and an operating system—turns latency into a probability distribution:

| Jitter Source | Backend Service | CPU Hardware Equivalent |
|---|---|---|
| Pauses | Garbage-collector pause | Interrupts, SMIs, throttling |
| Warm vs cold | Cold JIT compilation | L1/L2/L3 cache miss |
| Wrong guess | Untaken code path | Branch mispredict (~15+ cyc) |
| Contention | Thread scheduling | Core/socket cache bouncing |
| I/O path | Kernel TCP stack | PCIe hop + DMA + driver |

Even after pinning cores, disabling System Management Interrupts (SMIs), and running kernel bypass ([OS Fundamentals Ch 15](../os-fundamentals/04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md), [Ch 20](../os-fundamentals/06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md)), tuned C++ avoids Just-In-Time (JIT) and Garbage Collection (GC) pauses yet still lands at 1–5 µs wire-to-wire with an irreducible tail. One lost speculative bet loses the race.

Worse, a conventional Network Interface Card (NIC) is **store-and-forward**: it buffers the full Ethernet frame, verifies its checksum, and transfers it via Direct Memory Access (DMA) across PCI Express (PCIe) before software sees byte zero. At 10 Gb/s, waiting for a 112-byte market-data frame costs ~90 ns before the CPU executes a single instruction.

A Field-Programmable Gate Array (FPGA)—an integrated circuit whose logic gates and wiring are reconfigured by code—eliminates both bottlenecks at once.

## 2. The Mental Model in One Picture

Inside an exchange colocation ("colo") cage—where equalized fiber guarantees fair rack distance (see [OS Fundamentals Ch 19](../os-fundamentals/06-low-latency-labs-and-drills/19-hft-networking-wire-to-trade.md))—the FPGA owns the nanosecond **data plane**, while the host CPU is demoted to the microsecond-to-millisecond **control plane**:

```text
  EXCHANGE MATCHING ENGINE (equalized colo fiber)
          │ UDP multicast             ▲ pre-built order
          ▼ market data               │ (TCP/OUCH/UDP)
  ┌───────────────────────────────────────────────────┐
  │ Layer-1 Optical/Electrical Switch (~3.6–4 ns)     │
  └───────────────────────┬───────────────────────────┘
                          ▼
  ┌───────────────────────────────────────────────────┐
  │ FPGA DATA PLANE (~40–100 ns, zero jitter)         │
  │ SerDes/MAC → cut-through parse → BRAM hot book    │
  │   → trigger compare → parallel risk gates → TX    │
  └───────────────────────┬───────────────────────────┘
                          │ PCIe DMA (~790 ns RTT)
                          ▼
  ┌───────────────────────────────────────────────────┐
  │ HOST CPU CONTROL PLANE (µs–ms)                    │
  │ Full books, alpha models, fair value, risk limits │
  │ Arms triggers & pre-built order templates on card │
  └───────────────────────────────────────────────────┘
```

This is identical to a network router's architecture: the CPU runs the slow control plane (updating fair values, limits, and armed triggers), while dedicated silicon runs the forwarding plane. When a triggering tick hits the wire, a pre-built order starts leaving the FPGA before the host CPU even knows the packet existed.

## 3. How It Actually Works

### 3.1 Spatial Silicon: LUTs, BRAM, DSP & Determinism

A CPU computes **in time**: a fixed core fetches and visits instructions sequentially. An FPGA computes **in space**: your code compiles into a physical assembly line laid out across a grid of configurable hardware blocks:

- **Look-Up Tables (LUTs) & Flip-Flops:** tiny truth tables implementing arbitrary boolean logic, separated by 1-bit registers clocked in lockstep.
- **Block RAM (BRAM) & UltraRAM (URAM):** on-chip static memory blocks (tens of MB total) with deterministic 1-cycle read latency—no cache hierarchy, no misses.
- **Digital Signal Processing (DSP) slices:** hardwired multiply-accumulate units for pricing math and tiny on-chip Machine Learning (ML) models.
- **Serializer/Deserializer (SerDes):** analog-digital transceivers converting high-speed serial wire bits into parallel internal words.

```text
CPU (temporal): 1 core visits steps sequentially
  fetch → decode → exec → cache miss? branch miss?
  (same input → different latency distribution)

FPGA (spatial): every step is dedicated silicon
  wire ─▶[parse]─▶[book]─▶[trigger]─▶[risk]─▶[TX]
           2 ns     2 ns     2 ns      2 ns   ...
  (stage N runs msg K while stage N-1 runs msg K+1)
```

Determinism follows by physics. There are no caches to miss, no OS interrupts, and no branch predictors—both sides of an `if/else` execute simultaneously as parallel circuits and a multiplexer selects the winning wire. Pipeline latency is a compile-time constant:

```text
  t_pipeline = n_stages × t_clk
  t_clk      = 1000 ÷ f_MHz  (ns)

  322 MHz (10G MAC native clock) → 3.1 ns / stage
  500 MHz (aggressive hot path)  → 2.0 ns / stage
```

Because every stage completes in one clock edge with zero backpressure, `p50 = p99 = p99.999`. Vendors quote a single cycle-exact latency number rather than a percentile curve.

### 3.2 Cut-Through Parsing & Tick-to-Trade Budget

Ethernet delivers bytes serially. Serialization time depends strictly on wire speed:

```text
  t_ser(bytes) = bytes × 8 ÷ line_rate
    10 Gb/s → 0.80 ns / byte  (112 B frame = 89.6 ns)
    25 Gb/s → 0.32 ns / byte  (112 B frame = 35.8 ns)
```

A cut-through FPGA pipeline decodes each word the cycle it arrives—matching the Ethernet/IP/UDP headers while the payload is still on the wire, and firing a trigger before the End Of Packet (EOP). Acting before the 4-byte Frame Check Sequence (FCS) Cyclic Redundancy Check (CRC) trailer arrives creates three design choices:

1. **Wait for FCS (safe default):** pay the remaining bytes until EOP before releasing the order.
2. **Speculate and bound:** fire immediately and rely on hardware pre-trade risk gates to cap any rare corrupted-packet misfire.
3. **Speculate + egress CRC poison:** start serializing the outbound order immediately; because egress serialization overlaps the ingress tail, if the inbound FCS fails, the FPGA intentionally corrupts the *final* CRC byte of its own outgoing frame so the exchange switch drops it. Only hardware can un-send a packet already in flight.

Decomposing a competitive 10 Gb/s pure-FPGA tick-to-trade path shows where every nanosecond goes (PCS = Physical Coding Sublayer, 64b/66b encoding; MAC = Media Access Control framing):

| Stage | Operation | 10G Budget |
|---|---|---|
| 1 | Layer-1 switch/tap hop | 3.6–10 ns |
| 2 | RX SerDes + PCS/MAC | ~12–20 ns |
| 3 | Cut-through protocol parse | 5–15 ns |
| 4 | BRAM book/state + trigger | 5–15 ns |
| 5 | Pre-trade risk gates (parallel) | 0–10 ns |
| 6 | TX template + UDP/TCP + MAC | 15–35 ns |
| 7 | Egress serialization (50–90 B) | 40–72 ns |

Stages 2–6 sum to just **40–95 ns** of silicon. Stage 7 (emitting your order) and physical cabling (~4.9 ns/m in standard glass fiber vs ~3.4 ns/m in air-core hollow fiber) now rival or exceed the entire FPGA. Between cities the same speed-of-light gap goes macro—Chicago to New Jersey (~1,200 km) takes ~4 ms over line-of-sight microwave relays vs ~6.5 ms over fiber (see [OS Fundamentals Ch 19](../os-fundamentals/06-low-latency-labs-and-drills/19-hft-networking-wire-to-trade.md) for colo and radio physics).

**Worked micro-example: one Nasdaq ITCH Add Order at 10 Gb/s.** Nasdaq's binary ITCH market-data protocol (detailed in [Ch 02](02-market-data-protocols-itch-ouch-sbe.md)) rides over User Datagram Protocol (UDP) inside MoldUDP64 (adding a session ID and sequence number for gap detection). Tracking a 36-byte Add Order from Preamble and Start Frame Delimiter (SFD) through FCS at 0.8 ns/byte:

```text
  Wire Segment                    End Byte  Arrives
  ──────────────────────────────  ────────  ───────
  Preamble + SFD (8 B)                   8    6.4 ns
  Ethernet header (14 B)                22   17.6 ns
  IPv4 header (20 B)                    42   33.6 ns
  UDP header (8 B)                      50   40.0 ns
  MoldUDP64 header (20 B)               70   56.0 ns
  Message length (2 B)                  72   57.6 ns
  ITCH type..side (20 B)                92   73.6 ns
  Shares (4 B)                          96   76.8 ns
  Stock symbol (8 B)                   104   83.2 ns
  Price (4 B)                          108   86.4 ns
  FCS / CRC (4 B)                      112   89.6 ns
```

By **40.0 ns**, the FPGA has validated the multicast group while MoldUDP64 is still arriving. At **83.2 ns**, the symbol selects the armed trigger row; at **86.4 ns**, the price fires the comparator while the CRC is still on the wire.

Add 8 pipeline stages at 500 MHz (**16 ns**) for trigger + parallel risk checks and **~20 ns** for the TX stack: byte 0 of the pre-built order in Nasdaq's binary OUCH order-entry protocol hits the wire at **~122 ns** from frame start (**~36 ns** after the price byte), followed by ~40 ns to serialize a 50-byte OUCH frame.

By contrast, kernel-bypass software cannot start until EOP + CRC (**89.6 ns**), pays 500–800 ns for NIC DMA into RAM, 300–1,000 ns for a warm poll-mode parse/decision, plus TX DMA—landing at **1–5 µs** (10–40× slower, with tail variance). Note one honest detail: for a single ITCH Add Order, price is the final payload field, so cut-through saves only ~3.2 ns over EOP on that packet alone; its largest wins come from pre-arming at the symbol byte, skipping DMA entirely, and triggering on message #1 of a multi-message jumbo Mold packet while later messages are still arriving.

### 3.3 Feed Handlers, Hardware Pre-Trade Risk & Trigger-on-Wire

A gateware **feed handler** decodes the multicast stream at full 10G line rate (~14.8M minimum-size frames/second) with zero backpressure because every stage consumes one word per clock forever:

```text
  10G/25G Wire In
        │
        ▼
  [MAC/PCS] ─▶ [Eth/IP/UDP Filter] ─▶ [Mold Seq Check]
                                            │
                                     gap? ──┼─▶ stale flag
                                            │  (CPU heals)
                                            ▼
  [ITCH Field Extract] ─▶ [Hot Symbol Filter]
                                   │
                                   ▼
  [BRAM Hot Book] ─▶ [Trigger Compare] ─┐
                                        ▼
  [Parallel Risk Gates] ─────────▶ [AND: order_ok] ─▶ [TX]
   price ∧ qty ∧ notional ∧ ¬kill ∧ rate_ok
```

On-chip BRAM/URAM holds only the top price levels for curated hot symbols (a hardware L1 cache in front of the CPU's full DRAM book). If UDP drops a packet, the sequence checker flips a **stale flag** that inhibits all triggers while the host CPU runs the slow retransmission dance—just like a Kafka consumer pausing until a gap is healed.

**Pre-trade risk is law, not optional.** Under U.S. Securities and Exchange Commission (SEC) Rule 15c3-5 ("Market Access Rule") and the EU's Markets in Financial Instruments Directive II (MiFID II, RTS 6), every order must pass price-band, max-quantity, max-notional, duplicate-rate, and kill-switch checks *before* reaching the exchange. In software, *N* checks are *N* sequential branches. In gateware, all checks evaluate in parallel combinational logic and AND into one `order_ok` wire gating the transmitter—so ten risk checks cost roughly the same single-digit nanoseconds as one. Running counters (open orders, notional used) live in BRAM and are updated on the hot path while the CPU audits limits asynchronously.

**Hybrid "trigger-on-wire" (armed trigger) control plane.** Because streaming PCIe DMA costs ~790 ns Round-Trip Time (RTT), nothing on the nanosecond hot path can ask the CPU for advice. Instead, the CPU computes slow-changing intelligence—fair values, alpha signals, profit-and-loss limits, and fully serialized Transmission Control Protocol (TCP) or OUCH order frames with pre-computed headers—and writes them into card memory over PCIe:

```text
  CONTROL PLANE (CPU, µs–ms)
    • Full books (all symbols), fair value & ML models
    • Position/limit tracking, gap recovery, drop-copy
    • Writes armed triggers & serialized order templates
        │                                  ▲
        │ PCIe DMA (~790 ns RTT)           │ fast-fwd acks
        ▼                                  │ & fills
  DATA PLANE (FPGA, ns)
    • Hot-symbol partial book in BRAM/URAM
    • Trigger compare: "if ask(X) ≤ P, fire order #17"
    • Parallel risk gates + immediate wire TX
```

Like a database prepared statement, software prepares the order ahead of time; the FPGA binds one market trigger and transmits immediately. Four categories of logic deliberately stay on the CPU:

- **Daily iteration:** research experiments cannot wait for multi-hour hardware builds and risk sign-off.
- **DRAM-scale memory:** full-depth books across thousands of symbols and historical feature windows exceed on-chip RAM.
- **Non-race paths:** hedging, rebalancing, and smart order routing tolerate microseconds.
- **Auditable safety nets:** kill-switch policy, position reconciliation, and exchange drop-copy verification must stay quickly fixable.

Increasingly, firms compile quantized decision trees or tiny neural networks into DSP slices and LUTs (such as AMD's **FINN** quantized-inference flow on Alveo trading cards) to score a handful of microstructure features in fixed nanoseconds—refining trigger thresholds without crossing PCIe.

### 3.4 RTL vs HLS, Timing Closure & Simulation

Hardware engineers describe circuits at two abstraction levels—or via embedded hardware Domain-Specific Languages (DSLs) like Jane Street's **HardCaml** (OCaml), **Chisel** (Scala), or **SpinalHDL**/**Amaranth**:

| Dimension | RTL (SystemVerilog/VHDL) | HLS (C++ / SYCL → RTL) |
|---|---|---|
| Cycle control | Exact, edge by edge | Approximate via pragmas |
| Dev velocity | Slow; scarce experts | 5–10× faster iteration |
| Latency quality | Best possible | Worse worst-case tail |
| Best fit | MAC-adjacent hot path | Math blocks, risk logic |

Register-Transfer Level (RTL) code specifies exact registers and combinational paths; High-Level Synthesis (HLS—AMD Vitis HLS, Altera Quartus Prime / oneAPI SYCL) compiles annotated C++ into RTL. The build loop inverts software engineering: unit simulation is fast, while compilation takes hours.

```text
  Edit RTL / HardCaml / HLS
        │
        ▼
  Cycle-Accurate Sim (sec–min) ◀── 95% of dev loop
  Verilator + cocotb: pcap replay, golden-model diff,
  constrained-random fuzzing
        │
        ▼
  Synthesis + Place & Route ("the build"): 1–6+ hrs
  (run on nightly CI bitstream farms)
        │
        ▼
  Timing Closure: did every path beat t_clk (2 ns)?
  Fail → re-pipeline / floorplan & rebuild
        │
        ▼
  Bitstream → Lab Card → Risk Sign-Off → Production
```

**Timing closure is the boss fight.** At 500 MHz, every signal must traverse LUTs and die routing wires inside 2.0 ns. Adding a pipeline register helps close timing but *adds a cycle of latency*, creating a permanent three-way trade-off among clock frequency, pipeline depth, and total latency. Because full builds take hours, experimental strategy logic stays on the CPU.

## 4. In Production & Live Inspection

AMD (which acquired Solarflare in 2019 and Xilinx in 2022) dominates electronic trading silicon via the 16 nm **Virtex UltraScale+** family (VU7P/VU9P/VU13P) and purpose-built cards, alongside Arista (ex-Metamako, 2018) in-switch FPGAs and Cisco (ex-Exablaze, 2019) NICs. AMD's 7 nm **Versal** adaptive System-on-Chip (SoC) pairs FPGA fabric with hard ARM cores and AI engines for heavier hybrid workloads, while UltraScale+ still owns pure tick-to-trade. Altera—spun out of Intel with Silver Lake holding 51% (closed September 2025)—ships the competitive **Agilex** family, though trading IP gravity remains overwhelmingly AMD-centric.

| Layer | Production Systems | Headline Spec |
|---|---|---|
| Trading FPGA | AMD Alveo UL3524 / UL3422 | Sub-3 ns GTF SerDes |
| In-switch FPGA | Arista 7130 (VU7P/VU9P) | 4 ns L1; 39 ns MetaMux |
| Layer-1 / Mux | LDA Technologies Maze | 3.6 ns 25G L1; 50 ps sync |
| Frameworks/IP | Exegy nxFramework | 29 ns MAC; 53 ns TCP RTT |
| Hybrid NICs | AMD Solarflare; ExaNIC | Sub-µs kernel bypass |

The **AMD Alveo UL3524** is built specifically for this stack: a Virtex UltraScale+ class die wired to 64 ultra-low-latency GTF transceivers (sub-3 ns, ~7× faster than legacy FPGA SerDes), supporting on-chip pre-trade risk and FINN quantized AI inference (with the lower-port-count UL3422 targeting budget deployments). Putting gateware directly inside Arista 7130 switch slots deletes an entire external cable hop. Exegy's nxFramework reports 43 ns UDP RTT, 53 ns hardware TCP RTT, sub-100 ns tick-to-trade RTT, ~790 ns PCIe streaming DMA, and sub-1 µs FPGA risk gateways.

Every serious firm runs a portfolio matched to each strategy's alpha decay horizon:

| Deployment Tier | Tick-to-Trade | Typical Use Case |
|---|---|---|
| Pure FPGA response | ~40–100 ns | Top market makers, arb |
| Hybrid trigger | 100 ns – 1 µs | Most HFT desks |
| Tuned C++ bypass | 1–10 µs | Mid-freq makers, hedgers |
| Low-latency Java | 10–100 µs | Banks, brokers, venues |

**Live verification & inspection workflow.** Because you cannot attach `gdb` to a 500 MHz pipeline, production teams verify bitstreams through three gates:

1. **Golden-model simulation** (Verilator compiled C++ sim + Python `cocotb` testbench replaying exchange pcaps and asserting bit-exact book/order parity against a software reference):

```bash
# Compile RTL with Verilator & run cocotb pcap replay
verilator --cc --exe --build -O3 \
  -Irtl/ rtl/itch_trigger_top.sv
MODULE=test_itch_golden TOPLEVEL=itch_trigger_top \
  PCAP=nasdaq_open.pcap make -f cocotb.mk
```

2. **Timing-closure gate** in AMD Vivado (confirm Worst Negative Slack `WNS >= 0.000 ns` and Worst Hold Slack `WHS >= 0.000 ns` before any bitstream touches a lab card):

```tcl
# Vivado Tcl post-route timing check
open_checkpoint build/post_route.dcp
report_timing_summary -delay_type min_max \
  -max_paths 10 -file timing_signoff.rpt
```

3. **Wire-level capture & audit:** never trust host `clock_gettime()`. Measure port-to-port tick-to-trade using passive optical taps feeding hardware-timestamping capture cards (synchronized to picoseconds; see [Ch 04](04-clock-sync-white-rabbit-and-hw-timestamping.md)) following the Securities Technology Analysis Center (**STAC-T0**) "actionable latency" definition (last inbound needed bit to first outbound bit).

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

**Decoding "sub-100 ns" marketing claims.** Headline latency numbers are true answers to narrow questions. Always audit five hidden variables:

| Claim Type | What Is Actually Measured |
|---|---|
| "25 ns trigger" | Last *needed* byte in → first byte out |
| "Sub-100 ns tick-to-trade" | Wire-to-wire with pre-armed template |
| "STAC-T0" | Audited last-needed-bit → first-bit out |
| "Sub-3 ns SerDes" | Transceiver pins only; excludes MAC/RTL |

1. **Pre-armed vs computed:** firing a pre-built template takes ~40–100 ns; a strategy that parses multiple ticks, updates a book, and computes order fields in gateware lands at **300 ns – 1 µs**.
2. **Start-of-clock:** cut-through starts at the last *needed* byte, not EOP—valid, but incomparable to an EOP-referenced metric.
3. **FCS gamble:** speculating past CRC saves tens of nanoseconds over waiting for full checksum verification.
4. **The 25G RS-FEC trap:** 25 Gb/s cuts serialization 2.5× (0.32 ns/B), but standard 25G mandates Reed-Solomon Forward Error Correction (RS-FEC), whose block coding buffers ~100 ns unless the venue allows FEC-off over short colo fiber.
5. **Measurement boundary:** pins vs after Layer-1 switch vs through MAC shifts totals by 5–30 ns.

**Why not alternatives to FPGAs?**

| Alternative | Why It Loses Tick-to-Trade |
|---|---|
| ASIC | 12–24 mo spin + huge NRE vs weekly churn |
| GPU | PCIe + µs kernel launch (great for training) |
| DPU/SmartNIC | Embedded ARM cores reintroduce CPU jitter |
| Tuned CPU | 1–5 µs floor; right choice if alpha allows |

Application-Specific Integrated Circuits (ASICs) offer a slightly lower latency floor, but multi-million-dollar Non-Recurring Engineering (NRE) costs and year-long fab cycles break under weekly strategy and exchange-protocol churn. Data Processing Units (DPUs) like BlueField put ARM cores on the NIC, bringing software jitter back.

**Operational gotchas & the silicon plateau.**
- **Stale-book misfires:** a single missed multicast sequence number without a hardware stale-interlock can fire orders against phantom prices; always default-deny triggers on gap detection.
- **Silent risk-counter drift:** if host-side fill reconciliations drift from on-chip BRAM notional counters, hardware kill-switches either trip falsely or fail open—reconcile continuously via exchange drop-copy feeds.
- **Diminishing returns:** once silicon sits at ~40–90 ns, shaving another 8 ns costs millions while 2 meters of fiber (~10 ns) and microsecond-scale queueing jitter inside the exchange's own matching engine swamp the gain. Do not build custom RTL when your strategy's alpha lasts 50 µs—use branchless C++ ([Ch 05](05-mechanical-sympathy-and-branchless-cpp.md)) or zero-GC Java ([Ch 06](06-low-latency-java-aeron-chronicle-disruptor.md)) and ship 10× faster.

## 6. 60-Second Cheat Sheet

- **Why FPGAs win:** spatial pipelining removes cache, branch, and OS variance (`p50 = p99.999`) while cut-through parsing acts mid-packet before EOP.
- **Core math:** `t_pipeline = n_stages × (1000 ÷ f_MHz)` (2 ns/stage at 500 MHz); `t_ser = 0.8 ns/B` at 10 Gb/s (89.6 ns for a 112 B ITCH Add Order).
- **FCS trick:** hardware can speculate mid-packet and still "un-send" an order by corrupting its final outbound CRC byte if the inbound checksum fails.
- **Hardware risk:** SEC 15c3-5 and MiFID II checks run as parallel combinational gates ANDed into one `order_ok` wire—ten checks cost single-digit ns.
- **Control vs data plane:** ~790 ns PCIe DMA walls off the CPU; software prepares models, limits, and serialized order templates, and hardware fires armed triggers (optionally refined by tiny DSP/FINN ML models).
- **Build reality:** 95% of dev lives in Verilator + `cocotb` simulation; synthesis/place-and-route takes 1–6+ hours, and timing closure (`WNS ≥ 0`) governs latency.
- **Audit any sub-100 ns claim:** check pre-armed vs computed, byte-needed vs EOP, FCS wait vs gamble, 25G RS-FEC on vs off, and exact wire capture boundary.

**Index:** [HFT & Low-Latency](README.md) | **Next:** [02. Market Data Protocols: ITCH, OUCH & SBE](02-market-data-protocols-itch-ouch-sbe.md)
