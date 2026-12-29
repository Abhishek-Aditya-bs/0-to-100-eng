[← OS Fundamentals Index](../README.md) · Chapter 19 of 21 · Track: Low-Latency, Labs & Drills

# 19. HFT Networking: Wire to Trade

> **In High-Frequency Trading (HFT), the network is not plumbing—it is the product.** Every nanosecond still available to win is bought by *deleting* a layer (switches, interrupts, syscalls, protocol stacks, even the host CPU), never by merely tuning one.

---

## 1. The Engineering Problem

A Spring Boot microservice hides a 900 µs garbage-collection pause inside a 40 ms p99 and nobody notices. In automated market making or arbitrage, multiple firms compute the exact same trade decision—often a single comparison and subtraction—from the same price update, and the exchange matching engine fills whoever arrives first. A 900 ns hiccup, a thousand times smaller, loses the trade.

Physics sets the absolute budget before you write one line of code. Light travels at `c = 299,792,458 m/s` in vacuum, but standard single-mode telecom fiber has a group refractive index of ≈ 1.468:

```text
v_fiber = 299,792,458 ÷ 1.468 ≈ 204,200,000 m/s
        ≈ 204 m/µs  →  4.9 ns per metre of fiber
```

- **1 m patch cable:** 4.9 ns (cable management)
- **10 m to top-of-rack switch:** 49 ns (rack position)
- **100 m across a hall:** 490 ns (cage location)
- **1 km of fiber:** 4.9 µs (you already lost)

Two statistical traps distinguish HFT from normal backend engineering:

1. **Mean latency is marketing; burst p99.9 is reality.** The only ticks that matter occur when the market moves—precisely when your Network Interface Card (NIC) delivers a burst and caches are stressed.
2. **Jitter is worse than a slow mean.** A steady 5 µs system tells you which trades you can win. A system that runs at 2 µs usually and 40 µs occasionally suffers **adverse selection**—faster peers cancel stale quotes while your slow order fills only when the price moved against you.

Without wire-to-trade discipline, three things fail: you arrive **late** (zero fill), you trade **wrong** (a silent multicast drop desynchronizes your in-memory order book), or you remain **blind** (your log says 4 µs, the exchange says 11 µs, and without a shared hardware clock you cannot tell a code regression from a cabling change).

---

## 2. The Mental Model in One Picture

The industry calls this path **tick-to-trade**—or **wire-to-wire**, the honest name because both endpoints are measured on physical fiber, not inside user space:

```text
  +----------------------------------------------------+
  | EXCHANGE MATCHING ENGINE (trade / book update)     |
  +-------------------------+--------------------------+
                            | (1) UDP multicast A & B
  +-------------------------v--------------------------+
  | EQUAL-LENGTH CROSS-CONNECT (~4.9 ns/m)             |
  +-------------------------+--------------------------+
                            | (2) Cage ingress
  +-------------------------v--------------------------+
  | LAYER-1 SWITCH + TAP (Arista 7130: 3-5 ns)         |
  | Zero MAC lookup; passive sub-ns HW timestamp tap   |
  +-------------------------+--------------------------+
                            | (3) Direct fiber to NIC
  +-------------------------v--------------------------+
  | NIC: PHY HW Timestamp -> MAC -> DMA / Kernel Bypass|
  | (AMD Solarflare ef_vi / OpenOnload, NVIDIA XLIO)   |
  +-------------------------+--------------------------+
                            | (4) Zero-syscall poll
  +-------------------------v--------------------------+
  | FEED HANDLER: A/B arbitrate -> decode -> order book|
  +-------------------------+--------------------------+
                            | (5) Lock-free SPSC ring
  +-------------------------v--------------------------+
  | STRATEGY + PRE-TRADE RISK -> pre-built order       |
  +-------------------------+--------------------------+
                            | (6) Tuned TCP + CTPIO
  +-------------------------v--------------------------+
  | NIC TX -> ORDER GATEWAY -> EXCHANGE MATCHING ENGINE|
  +----------------------------------------------------+
```

Hold onto one structural asymmetry: **inbound market data is UDP multicast** (one-to-many, connectionless, no retransmission) so the exchange serves 400 firms simultaneously without per-client TCP serialization; **outbound order entry is TCP** because an order must arrive in order and exactly once. The two halves are tuned completely differently.

---

## 3. How It Actually Works

### 3.1 Colocation Physics, Switching & Hardware Timestamps

**Colocation ("colo")** rents rack space inside the exchange's facility—such as CME in Aurora (IL), Nasdaq in Carteret (NJ), NYSE in Mahwah (NJ), Cboe/MEMX/IEX in Equinix NY4/NY5 (Secaucus, NJ), LSE in Equinix LD4 (Slough), or Eurex/Xetra near Frankfurt—with a direct fiber **cross-connect** to the exchange handoff panel.

To prevent the closest rack from winning automatically, venues **equalize cross-connect lengths**: every customer gets identical total fiber (e.g., 70 m = 343 ns), with excess coiled in cabinets. Intra-hall geography is flattened, so the race moves *inside your cage*.

Between cities, glass itself is the bottleneck. Aurora (IL) to Carteret (NJ) is ≈ 1,185 km great-circle:

```text
Vacuum / Air: 1,185 km ÷ 299,792 km/s ≈ 3.95 ms
Real fiber:   1,330 km ÷ 204,200 km/s ≈ 6.50 ms
```

Because radio through air travels at > 99% of `c` (vs ~68% in glass) along straighter tower paths, firms run microwave, millimeter-wave, free-space laser, or hollow-core fiber links between Chicago and New Jersey. Because microwave offers narrow bandwidth (Mb/s class) and suffers rain fade, firms send compact price summaries over radio and keep the authoritative full book on fiber—the same fast-event vs durable-log split used with Kafka.

Inside the cage, switching latency depends on *when* a switch starts forwarding:

```text
(a) STORE-AND-FORWARD (~1-2 us, scales w/ frame size)
    [====== full frame ======] -> CRC check -> send

(b) CUT-THROUGH (~300-500 ns, size-independent)
    [14B Eth hdr][...tail still arriving...]
                 ^ lookup & transmit immediately

(c) LAYER-1 CROSSPOINT (Arista 7130: 3-5 ns)
    bits in ---> FPGA retimed crosspoint ---> bits out
```

- **Store-and-forward** buffers the entire frame to verify its Cyclic Redundancy Check (CRC), paying full **serialization delay** on every hop.
- **Cut-through** reads only the 14-byte Ethernet header and begins transmitting immediately—an acceptable trade on clean colo fiber.
- **Layer-1 crosspoint switches** (such as Arista's 7130 programmable Field-Programmable Gate Array (FPGA) platform) perform zero packet parsing or Media Access Control (MAC) lookup, fanning one cross-connect to N servers in **3–5 ns** (≈ 1 m of fiber) with zero queueing and identical delay per port. Embedded FPGA apps like `MetaMux` multiplex order streams in tens of nanoseconds (~39 ns), and `MetaWatch` taps traffic with sub-nanosecond hardware timestamps.

**Serialization delay** explains why colo port upgrades (10G → 25G → 100G) are latency projects, not bandwidth projects. Every Ethernet frame consumes 20 extra bytes on the wire (8-byte preamble/delimiter + 12-byte inter-frame gap):

```text
wire_bits        = (frame_bytes + 20) × 8
serialization_ns = wire_bits ÷ link_rate_Gbps
```

| Frame Size | Wire Bits | 10G Link | 25G / 100G Link |
|---|---|---|---|
| 64 B (min) | 672 | 67.2 ns | 26.9 ns / 6.7 ns |
| 120 B (order) | 1,120 | 112.0 ns | 44.8 ns / 11.2 ns |
| 320 B (tick burst) | 2,720 | 272.0 ns | 108.8 ns / 27.2 ns |
| 1,518 B (max MTU) | 12,304 | 1,230.0 ns | 492.0 ns / 123.0 ns |

Upgrading from 10G to 25G trims ~60% off serialization on every hop in both directions (~230 ns saved on a 320 B tick + 120 B order—equivalent to 47 m of fiber).

**Hardware timestamps eliminate observer effect.** Calling `clock_gettime()` after `recv()` measures Direct Memory Access (DMA), interrupts, and scheduling noise—not the wire. Instead, the NIC's physical layer (PHY) stamps packets as bits arrive using its Precision Time Protocol (PTP) Hardware Clock (PHC, `/dev/ptp0`), exposed via `setsockopt(SO_TIMESTAMPING)` (`SOF_TIMESTAMPING_RX_HARDWARE` / `TX_HARDWARE`) or directly on bypass ring completions. A roof Global Navigation Satellite System (GNSS) antenna feeds a grandmaster clock running IEEE 1588 PTP; Linux's `ptp4l` disciplines `/dev/ptp0` to tens of nanoseconds, and `phc2sys` syncs the OS clock (see [Chapter 18](../05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md); Network Time Protocol's ~1 ms error equals 200 km of fiber).

Better still, a **passive optical or Layer-1 tap** (`MetaWatch`, Napatech, cPacket, Pico/Corvil) stamps both inbound ticks and outbound orders on a single external oscillator—removing clock-offset drift and server-stall blind spots. In Europe, **MiFID II RTS 25** legally mandates HFT business clocks stay within **100 µs of Coordinated Universal Time (UTC)** at **≤ 1 µs granularity** (far stricter than the US Consolidated Audit Trail's tens-of-milliseconds bar), so global firms standardize on PTP everywhere.

### 3.2 Market Data: Multicast, IGMP & A/B Feed Arbitration

Exchanges broadcast order-book deltas over **UDP multicast** because unicast TCP serializes N sends (guaranteeing subscriber #1 wins unfairly) and forces per-subscriber state. Like a partitioned Kafka topic, each multicast channel carries strict monotonic sequence numbers—except retransmission windows are tiny, so falling behind is an outage.

Hosts subscribe via **Internet Group Management Protocol (IGMP)**—ideally **Source-Specific Multicast (SSM)** joining `(source S, group G)`—while upstream routers build distribution trees with Protocol Independent Multicast (PIM) and L2 switches enable **IGMP snooping** so traffic only reaches subscribed ports.

Because UDP never retransmits, venues publish every packet twice on physically disjoint **A and B feeds** with identical sequence numbers. Your feed handler runs **line arbitration**, consuming both and emitting whichever copy arrives first:

```text
Time -------------------------------------------------->
Feed A: [7]     [8]               [10]    [11]
Feed B:     [7]     [8]     [9]       [10]    [11]
Out:    [7]     [8]         [9]   [10]    [11]
         ^A      ^A          ^B    ^A      ^A
                             (A dropped 9; B saved it)
```

The arbitrator lives on the hottest path and must be allocation-free and branch-predictable:

```text
on packet p with sequence s:
  if s == expected:          # fast path: zero added lag
    emit(p); expected += 1
    drain_contiguous(pending, expected)
  elif s < expected:
    drop(p)                  # duplicate from slower feed
  else:                      # s > expected: gap/reorder
    pending.stash(s, p)
    arm_gap_timer(few_ms)
```

If *both* feeds miss a sequence—usually a host NIC ring overflow during a **multicast microburst**—the handler recovers via a TCP retransmission channel for small gaps, or joins a cyclic UDP **snapshot feed** while buffering live increments and replaying forward (identical to Kafka log compaction + tail replay). Examples include CME **MDP 3.0** using Simple Binary Encoding (SBE, fixed-offset pointer arithmetic with zero parsing) and Nasdaq **TotalView-ITCH** over MoldUDP64.

Keep feed handlers deterministic: one pinned core per channel, lock-free Single-Producer Single-Consumer (SPSC) ring handoff to strategy ([Chapter 09](../02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md)), zero heap allocation after startup, lazy field decoding, and zero conflation (skipping a delta corrupts the book permanently).

### 3.3 Host Datapath: Kernel Bypass vs Tuned Kernel & Order-Entry TCP

Crossing the OS network stack costs interrupts, syscalls, copies, and context switches. Trading stacks climb a deletion ladder (see [Chapter 15](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md) for Data Plane Development Kit (DPDK) and `AF_XDP` internals):

| Tier | Stack / API | Wire-to-App | What It Deletes |
|---|---|---|---|
| 0. Default | Linux sockets | ~15–50 µs | Nothing |
| 1. Kernel | `SO_BUSY_POLL` | ~5–15 µs | IRQ + wakeup |
| 2. Bypass | OpenOnload / XLIO | ~1–3 µs | Syscall + copy |
| 3. Raw L2 | `ef_vi` / DPDK | ~0.7–1.5 µs | Generic TCP/IP |
| 4. Hardware | NIC FPGA (HDL) | ~50–150 ns | Host CPU + PCIe |

- **AMD Solarflare (`OpenOnload`, `TCPDirect`, `ef_vi`):** **OpenOnload** intercepts POSIX sockets transparently via `LD_PRELOAD` (zero code changes), running user-space TCP/UDP directly on Solarflare X2522/X3522 NICs (or `AF_XDP` fallback). **TCPDirect** drops POSIX overhead for tighter user-space TCP. **`ef_vi`** exposes raw Layer-2 Virtual Interface rings (`ef_eventq_poll()` / `ef_vi_receive_post()`) for custom feed parsers—no TCP, ARP, or IP reassembly, burning 100% of a pinned core.
- **NVIDIA XLIO:** Designated successor to legacy VMA on ConnectX and BlueField NICs, delivering `LD_PRELOAD` user-space TCP/UDP over Remote Direct Memory Access (RDMA) verbs; raw Layer-2 uses DPDK or verbs directly.

For outbound orders, bypass NICs slash Peripheral Component Interconnect Express (PCIe) latency with **Programmed I/O (PIO)** (writing small frames directly to NIC memory-mapped I/O (MMIO) to skip a DMA fetch) and **Cut-Through PIO (CTPIO)**, plus **TX warming** (running periodic dummy frames through the send path without transmitting so instruction cache, Translation Lookaside Buffer (TLB, [Chapter 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md)), and branch predictors never go cold):

```text
DMA:   CPU->RAM -> doorbell -> NIC PCIe read -> wire
PIO:   CPU writes NIC MMIO buffer -> wire (1 PCIe trip)
CTPIO: CPU writes NIC -> wire TX starts mid-write
```

**Staying in the kernel (risk engines, recorders, control planes):** On Linux 6.12 / 6.18 / 7.3 LTS and 7.4 mainline, the default Message Signaled Interrupts (MSI-X) → hardirq → softirq New API (NAPI) → thread wakeup path ([Chapter 06](../02-kernel-and-concurrency/06-syscalls-interrupts-and-context-switches.md), [Chapter 11](../03-storage-and-networking/11-network-rx-tx-path-napi-and-steering.md)) wakes threads with cold L1/L2 caches. Fix it with:

1. **Busy polling:** `SO_BUSY_POLL` per socket, or epoll busy polling. Hard constraint: *every file descriptor in an epoll set must share one NAPI queue ID*, enforcing **1 NIC queue : 1 epoll : 1 thread : 1 core**.
2. **Per-queue NAPI tuning:** Netlink `napi-set` sets `gro-flush-timeout`, `defer-hard-irqs`, `irq-suspend-timeout` (masks hardware IRQs continuously while epoll finds work), or `threaded: busy-poll` without altering bulk queues on the same NIC.
3. **Deterministic steering & core isolation:** Use `ethtool -N` ntuple exact-match rules (unlike Receive Side Scaling (RSS) hashing) to pin a multicast feed to one RX queue, bind its IRQ and Transmit Packet Steering (XPS) to one core, disable interrupt coalescing (`rx-usecs 0 rx-frames 1`), and isolate the core (`isolcpus`, `nohz_full`, `rcu_nocbs`, `irqaffinity`, C-states off, NIC and RAM on the same Non-Uniform Memory Access (NUMA) node with Intel Data Direct I/O (DDIO) into L3—[Chapter 04](../01-hardware-and-memory/04-allocators-fragmentation-and-numa.md), [Chapter 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)).

**Order-entry TCP tuned hard:** Venues layer session protocols (CME iLink 3, Nasdaq OUCH/SoupBinTCP, Financial Information eXchange (FIX)) over TCP. Five rules keep it fast:

- **Kill Nagle + Delayed ACK:** Always set `TCP_NODELAY`; otherwise Nagle holds small back-to-back orders waiting for an ACK the peer delays for tens of milliseconds. Re-arm `TCP_QUICKACK` (non-sticky in Linux) after receives if needed.
- **Disable slow start after idle:** Set `net.ipv4.tcp_slow_start_after_idle = 0` so a quiet market does not collapse the congestion window before your next order. Keep `tcp_timestamps = 1`; tune `SO_SNDBUF` / `TCP_NOTSENT_LOWAT` modestly.
- **Ignore WAN congestion control:** CUBIC vs BBR is irrelevant for 100-byte orders on a 1-hop, contention-free cross-connect.
- **Pre-build everything:** Establish sessions at start of day, pre-fault and pin buffers, pre-populate static header/account fields in templates (hot path stamps only price, quantity, and sequence), and run TX warming.
- **Track session sequences:** `send()` returning success only means bytes entered a buffer; the exchange's own sequence-numbered acknowledgement is the sole proof of order state.

Surrounding Java services (risk, routing, order management) hold single-digit microseconds using off-heap `DirectByteBuffer`/Chronicle memory, object pools, Aeron/LMAX Disruptor rings, Generational ZGC or Shenandoah, and market-open warm-up loops—while guarding against JVM safepoints and Just-In-Time (JIT) de-optimization.

### 3.4 Worked Full Tick-to-Trade Latency Budget

Measure four timestamps so sub-budgets never hide behind each other: `T1` (external tap or NIC RX hardware timestamp), `T2` (app reads payload via the CPU Time Stamp Counter (TSC), using `RDTSCP` on `constant_tsc`/`nonstop_tsc`), `T3` (app invokes `send()`), and `T4` (external tap or NIC TX hardware timestamp). `T4 - T1` is honest wire-to-wire tick-to-trade.

Worked budget for a software kernel-bypass stack (`OpenOnload`/`ef_vi` hybrid) on a 30 m cross-connect + 5 m cage patch (320 B market tick in, 120 B order out):

| Stage | 10G Link | 25G Link | Basis |
|---|---|---|---|
| Fiber in (30 m + 5 m) | 172 ns | 172 ns | 4.9 ns/m |
| Arista 7130 L1 fan-out | 4 ns | 4 ns | Vendor spec |
| Serialize 320 B tick | 272 ns | 109 ns | Computed |
| NIC RX + bypass DMA | ~800 ns | ~800 ns | Typical band |
| A/B + SBE decode + book | ~350 ns | ~350 ns | Typical band |
| Strategy + risk check | ~200 ns | ~200 ns | Typical band |
| Encode + userspace TCP | ~300 ns | ~300 ns | Typical band |
| NIC TX with CTPIO | ~400 ns | ~400 ns | Typical band |
| Serialize 120 B order | 112 ns | 45 ns | Computed |
| Fiber out (35 m) | 172 ns | 172 ns | 4.9 ns/m |
| **Total Wire-to-Wire** | **~2.78 µs** | **~2.55 µs** | **Sum** |

Three structural truths jump out: **physics** (fiber + serialization) is ~22% (~630 ns at 10G), **NIC crossings** are ~45% (~1.2 µs—the single biggest block), and **trading logic** is only ~7% (~200 ns). Across stack tiers (wire-to-wire):

| Deployment Tier | Typical Wire-to-Wire | Primary Bottleneck |
|---|---|---|
| Tuned Kernel (`SO_BUSY_POLL`) | ~8–15 µs | Kernel TCP/IP stack |
| OpenOnload / XLIO (`LD_PRELOAD`) | ~2.5–3.5 µs | POSIX + PCIe crossing |
| Raw `ef_vi` + TCPDirect | ~1.3–2.5 µs | PCIe crossing + app |
| NIC FPGA (Verilog/VHDL) | ~150–400 ns | Serialization + PHY |

---

## 4. In Production & Live Inspection

Real colo deployments combine an Arista 7130 Layer-1 replicator + `MetaWatch` passive tap feeding AMD Solarflare X2522/X3522 (OpenOnload/`ef_vi`) or NVIDIA ConnectX (XLIO) cards, with CME MDP 3.0/iLink 3 and Nasdaq ITCH/OUCH sessions pinned per core.

**Launch & inspect OpenOnload (zero code changes):**

```bash
EF_POLL_USEC=100000 EF_TX_PUSH=1 EF_PIO=1 EF_CTPIO=1 \
EF_STACK_PER_THREAD=1 \
onload --profile=latency ./trading_engine

# Inspect live user-space stacks, drops, & PIO usage
onload_stackdump lots
```

**Verify hardware timestamping & PTP synchronization:**

```bash
# Confirm NIC supports hardware RX/TX timestamps + PHC
ethtool -T eth0

# Check PTP offset from grandmaster (target: < 100 ns)
pmc -u -b 0 'GET CURRENT_DATA_SET'
```

**Pin queues, kill coalescing, check drops & NUMA node:**

```bash
# Exact-match flow steering: multicast group -> RX queue 3
ethtool -N eth0 flow-type udp4 \
  dst-ip 233.54.12.1 dst-port 14310 action 3

# Disable interrupt coalescing & set XPS for core 5 (0x20)
ethtool -C eth0 rx-usecs 0 rx-frames 1
echo 20 > /sys/class/net/eth0/queues/tx-3/xps_cpus

# Check NIC-level drops & PCIe NUMA locality
ethtool -S eth0 | grep -iE 'drop|err|miss|ovf'
cat /sys/class/net/eth0/device/numa_node

# Per-NAPI IRQ suspension on modern Linux (netlink YNL)
./tools/net/ynl/pyynl/cli.py --spec netdev.yaml \
  --do napi-set --json='{"id":345,"defer-hard-irqs":100,
  "gro-flush-timeout":20000,"irq-suspend-timeout":50000}'
```

**Audit multicast membership, `rp_filter`, and order-entry TCP:**

```bash
ip maddr show dev eth0
sysctl net.ipv4.conf.all.rp_filter
sysctl net.ipv4.tcp_slow_start_after_idle
ss -tin '( dport = :9000 )'   # verify nodelay, cwnd, rtt
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

**Five ways latency benchmarks lie:**

| Trap | Failure Mode | Honest Fix |
|---|---|---|
| Coordinated omission | Stalled generator hides stall | Fixed-rate + HdrHistogram |
| Reporting averages | 4 µs mean hides 400 µs tail | Burst p99.9 & max |
| Software timestamps | Measures scheduler, not wire | NIC HW / external tap |
| Idle benchmarks | Misses microburst contention | Replay real market bursts |
| Self-measurement | Ruler measures itself | Passive Layer-1 tap |

**Tail-latency archaeology:** When p50 is clean and p99.9 spikes, suspect the host before the wire: page faults/TLB misses (1–100 µs → pre-fault + huge pages), C-state exits (1–50 µs → disable C-states, inspect `turbostat`), stray IRQs (1–20 µs → `/proc/interrupts`), TLB shootdown Inter-Processor Interrupts (IPIs, 1–10 µs → never `mmap`/`munmap` during trading), timer ticks (~1 µs → `nohz_full`), JVM GC/safepoints, or BIOS **System Management Interrupts (SMIs)** (10 µs–1 ms invisible to Linux; catch with `hwlat` detector).

**Operational gotchas:**

- **Silent multicast black holes:** Reverse-path filtering (`rp_filter=1`) silently drops asymmetric multicast feeds on multi-homed hosts. Missing IGMP queriers cause feeds to expire mid-session; late joins miss opening auctions.
- **Cold-cache first tick:** Without periodic TX warming, the first order after a calm stretch misses L1i, TLB, and branch predictors—costing microseconds right when volatility returns.
- **A/B feed skew & gap timers:** A gap timer that is too short triggers useless TCP retransmission storms; too long freezes your book during a breakout. Measure normal A-vs-B skew continuously.
- **Do not jump straight to FPGA or hand-rolled TCP:** Start at **Tier 2** (`OpenOnload`/`XLIO`)—one wrapper script buys a 10× win. Move *market data* to Tier 3 (`ef_vi`/DPDK) only after profiling proves sockets are the bottleneck. Keep order entry on a battle-tested TCP stack; a mis-sequenced custom TCP bug is a financial incident, and FPGA HDL pipelines surrender standard debuggers and fast iteration.
- **Know why adjacent tools do not replace bypass here:** `io_uring` ([Chapter 13](../03-storage-and-networking/13-io-uring-and-modern-async-io.md)) stays at Tier 1 (great for recorders/storage); `AF_XDP` wins portability/cloud but trails native poll-mode drivers; RDMA over Converged Ethernet (RoCE) works *inside* your cluster (no exchange exposes matching-engine memory); QUIC/HTTP/3 solves WAN loss and adds useless overhead on a 5 m cable; public cloud excels at backtesting/research but fails geography and hypervisor jitter for the last microsecond.

---

## 6. 60-Second Cheat Sheet

- **Fiber constant:** Light in glass travels at ≈ 204 m/µs (**4.9 ns/m**); equal-length colo coils flatten hall distance, moving the race inside your cage and onto microwave across cities (3.95 ms air vs 6.5 ms fiber, Chicago–NJ).
- **Switching & ports:** Store-and-forward (~1–2 µs) → cut-through (~300–500 ns) → Layer-1 crosspoint (Arista 7130, **3–5 ns**, zero MAC lookup). Upgrading 10G → 25G cuts serialization delay ~60%.
- **Honest measurement:** Timestamp at the NIC PHY (`SO_TIMESTAMPING` + PTP/GNSS, MiFID II ≤ 100 µs UTC) or better, a passive external tap (`MetaWatch`) measuring both legs on one clock.
- **Market data:** UDP multicast + IGMP/SSM snooping + A/B line arbitration (zero-lag fast path `s == expected`, gap timer + TCP/snapshot recovery); watch `rp_filter` and microburst drops.
- **Kernel bypass ladder:** Start with `OpenOnload` or `NVIDIA XLIO` (`LD_PRELOAD` + PIO/CTPIO + TX warming); reserve `ef_vi`/DPDK for market data and FPGAs for sub-500 ns strategies.
- **Tuned kernel rule:** `SO_BUSY_POLL` + per-NAPI `irq-suspend-timeout` + `ethtool -N` ntuple steering requires **1 NIC queue : 1 epoll : 1 pinned isolated core**.
- **Order-entry TCP:** Always set `TCP_NODELAY`, disable `tcp_slow_start_after_idle`, pre-build templates on pre-faulted buffers, and treat exchange sequence acks—never `send()`—as truth.

---

**Previous:** [18. Time, Clocks (TSC/vDSO/PTP) & Tracing](../05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [20. Low-Latency Tuning Playbook](20-low-latency-tuning-playbook.md)
