[← OS Fundamentals Index](../README.md) · Chapter 11 of 22 · Track: Storage & Networking

# 11. Network RX/TX Path, NAPI & Packet Steering

> **The Linux network stack is a chain of roughly a dozen bounded queues between the physical wire and your `read()` call. Almost every mysterious p99.9 spike or silent packet drop in production is one of those queues overflowing, being drained by the wrong CPU, or waking up too late.**

---

## 1. The Engineering Problem

Imagine a Spring Boot microservice on Kubernetes that answers a gRPC request in 400 µs of measured application time. Your p50 end-to-end latency is 1.2 ms, but your p99.9 spikes to 41 ms—and neither Java Flight Recorder (JFR) nor Micrometer shows anything slow.

| Suspect | Where It Lives | Smoking Gun |
| :--- | :--- | :--- |
| Softirq starved by JVM | NAPI on busy core | `time_squeeze` rising |
| Wrong CPU ran packet | Steering mismatch | Cross-socket L3 misses |
| NIC RX ring overflow | Hardware DMA ring | `rx_missed_errors` > 0 |
| Socket queue overflow | `sk_rcvbuf` / backlog | `TcpExtTCPBacklogDrop` |
| Nagle + delayed ACK | TCP send path | Exact ~40 ms stalls |

Notice the pattern: none of these is "the network is slow." They are scheduling, batching, and queueing decisions inside your own Linux host.

Standard debugging tools create a blind spot. `tcpdump` shows frames on the wire *outside* your service; application timers start *after* `read()` returns. Everything that causes tail spikes lives in between—across queues whose only witnesses are counters in `/proc/net/` and `ethtool -S`.

If you have tuned Apache Kafka, you already know this shape. You do not debug Kafka tail latency by blaming Ethernet; you inspect `RecordAccumulator`, `batch.size`, `linger.ms`, and which thread drains the buffer. The kernel network stack is the exact same pipeline one layer down, split into two opposite problems:

- **Receive (RX) is push:** Hardware decides when packets arrive, so the kernel's job is absorbing bursts without dropping frames or melting CPUs.
- **Transmit (TX) is pull:** Software decides when bytes leave, so the kernel's job is pacing and bounding queues so you never trap packets behind milliseconds of bufferbloat.

---

## 2. The Mental Model in One Picture

Read the RX pipeline top-to-bottom and the TX pipeline top-to-bottom. Every stage marked `[cap]` has a finite depth limit and a drop counter.

```text
  ── RECEIVE (RX): WIRE TO read() ──

  Wire (Ethernet frame, NIC MAC checks FCS)
    │
    ▼
  ┌──────────────────────────────────────────────────────┐
  │ NIC Hardware + RX Descriptor Ring              [cap] │
  │  1. RSS 4-tuple hash picks RX queue                  │
  │  2. DMA payload into pre-mapped host page            │
  │  3. Bump producer index, fire MSI-X IRQ              │
  └──────────────────────────────────────────────────────┘
    │  Hard IRQ on pinned CPU (smp_affinity_list)
    ▼
  ┌──────────────────────────────────────────────────────┐
  │ Driver Hard IRQ Handler (~zero work)                 │
  │  Mask queue IRQ -> napi_schedule() -> NET_RX_SOFTIRQ │
  └──────────────────────────────────────────────────────┘
    │
    ▼
  ┌──────────────────────────────────────────────────────┐
  │ NAPI Poll Loop (net_rx_action / threaded)      [cap] │
  │  1. XDP hook runs BEFORE sk_buff allocation          │
  │  2. Wrap DMA buffer in sk_buff (skb)                 │
  │  3. GRO merges same-flow segments into 1 big skb     │
  └──────────────────────────────────────────────────────┘
    │  Optional: RPS/RFS -> IPI -> per-CPU backlog [cap]
    ▼
  ┌──────────────────────────────────────────────────────┐
  │ Protocol Stack (ip_rcv -> netfilter -> tcp_v4_rcv)   │
  │  4-tuple lookup in ehash / lhash                     │
  │  - Socket locked by user? -> sk_backlog        [cap] │
  │  - Out-of-order segment?  -> OFO rb-tree       [cap] │
  │  - In-order segment?      -> sk_receive_queue  [cap] │
  └──────────────────────────────────────────────────────┘
    │  sk_data_ready() wakes epoll / blocked reader
    ▼
  recvmsg() / read() copies to userspace & frees skb

  ── TRANSMIT (TX): sendmsg() TO WIRE ──

  sendmsg() / write()
    │  Copy into skbs charged to sk_sndbuf         [cap]
    ▼
  ┌──────────────────────────────────────────────────────┐
  │ TCP / UDP Layer (tcp_write_xmit)                     │
  │  Gated by min(cwnd, rwnd, EDT pacing)                │
  │  TSO / GSO builds 1 super-skb (up to 64 KB)          │
  └──────────────────────────────────────────────────────┘
    │  ip_queue_xmit -> netfilter -> XPS picks TX queue
    ▼
  ┌──────────────────────────────────────────────────────┐
  │ Qdisc (fq_codel / fq / mq) + BQL               [cap] │
  │  Pacing & fairness; BQL caps NIC in-flight bytes     │
  └──────────────────────────────────────────────────────┘
    │  ndo_start_xmit writes TX descriptor + doorbell
    ▼
  ┌──────────────────────────────────────────────────────┐
  │ NIC TX Ring -> DMA Read -> TSO Split -> Wire   [cap] │
  │  TX completion IRQ -> NAPI frees skb & sk_sndbuf     │
  └──────────────────────────────────────────────────────┘
```

---

## 3. How It Actually Works

### 3.1 The RX Path, Descriptor Rings & NAPI

**The RX ring is a contract, not a data buffer.** It is a circular array of fixed-size *descriptors* in host RAM, each storing a Direct Memory Access (DMA) address and length pointing to a memory buffer the driver pre-allocated. The Network Interface Card (NIC) never allocates RAM; it fills buffers you already handed it.

```text
  RX Descriptor Ring (e.g. 1024 entries via ethtool -g)

  idx   0     1     2     3     4     5   ...  1023
      ┌────┬────┬────┬────┬────┬────┬────┬────┐
      │addr│addr│addr│addr│addr│addr│ .. │addr│
      │len │len │len │len │len │len │ .. │len │
      └────┴────┴────┴────┴────┴────┴────┴────┘
             ▲                ▲
             │                │
       Consumer (driver)   Producer (NIC)
       drains via NAPI     DMAs new frames here

  Unread = Producer - Consumer
  Unread == Ring Size -> NIC drops -> rx_missed_errors++
```

Modern drivers pull those receive buffers from the kernel's **`page_pool`** allocator—a per-queue recycle cache of already-DMA-mapped pages. Calling `dma_map_page` per packet touches the I/O Memory Management Unit (IOMMU), which is fatal at 10 million packets per second (Mpps). Just like the per-CPU slab caches in [Chapter 4](../01-hardware-and-memory/04-allocators-fragmentation-and-numa.md), `page_pool` avoids cross-core locks and repeated mappings.

Crucially, resizing the RX ring (`ethtool -G eth0 rx 4096`) **never increases throughput**. It only buys softirq scheduling slack—time to absorb a burst if a JVM thread or another task steals the core for 200 µs.

**Hard IRQ and NAPI.** When DMA finishes, the NIC fires a Message Signaled Interrupts eXtended (MSI-X) write. Unlike legacy shared pins, MSI-X gives every RX queue its own interrupt vector pinned to a specific CPU. The driver's hard Interrupt Request (IRQ) handler does almost nothing:

1. Mask this queue's hardware interrupt on the NIC.
2. Call `napi_schedule()` to add the queue to this CPU's poll list.
3. Raise `NET_RX_SOFTIRQ` and return.

Masking is non-negotiable. A 10 Gbit/s link carrying 64-byte frames delivers **14.88 Mpps**—an interrupt per packet would spend 100% of CPU cycles saving registers. New API (NAPI), Linux's hybrid interrupt-then-poll mechanism (built on the hardirq/softirq split from [Chapter 6](../02-kernel-and-concurrency/06-syscalls-interrupts-and-context-switches.md)), solves this with one rule: **interrupt for the first packet, poll for the rest.**

`net_rx_action` executes the driver's `poll(napi, budget)` function under strict limits so networking cannot starve userspace forever:

| Limit | Location | Default | Meaning |
| :--- | :--- | :--- | :--- |
| Per-NAPI weight | Driver | 64 | Max RX packets per poll |
| `netdev_budget` | `net.core` | 300 | Packets per softirq run |
| `netdev_budget_usecs` | `net.core` | 2000 | Max µs per softirq run |
| `dev_weight` | `net.core` | 64 | Backlog pkts per round |

A poll call may reclaim unlimited TX completions, but at most `budget` RX packets. If it empties the ring early, it calls `napi_complete_done()` and re-arms the hardware IRQ. If it exhausts `netdev_budget` or `netdev_budget_usecs`, the kernel stops, increments **`time_squeeze`**, and may defer remaining work to `ksoftirqd`—a normal `SCHED_OTHER` kernel thread that must now fight your JVM for CPU time.

You read these drops straight from `/proc/net/softnet_stat` (one hex row per CPU, no headers):
- **Column 1:** Total packets processed.
- **Column 2:** Packets dropped because the per-CPU backlog (`netdev_max_backlog`) overflowed.
- **Column 3:** `time_squeeze` events (budget or 2000 µs limit hit).
- **Columns 10–11:** `received_rps` (IPI wakeups) and `flow_limit_count`.

**Threaded NAPI.** Writing `echo 1 > /sys/class/net/eth0/threaded` moves NAPI polling out of unschedulable softirq context into a per-queue kernel thread (`napi/<iface>-<id>`). You can now pin it with `taskset` and set real-time scheduling priorities ([Chapter 7](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)). Watch one quirk: NAPI IDs are assigned in reverse order relative to thread PIDs, so verify queue-to-PID mapping via the `netdev-genl` netlink `napi-get` interface rather than guessing by number.

**XDP and GRO.** Inside the driver's NAPI poll—*before* the kernel allocates an `sk_buff` (`skb`, the per-packet metadata struct)—sits the **eXpress Data Path (XDP)** hook. XDP programs drop DDoS floods or redirect frames at line rate before the stack ever runs (full details in [Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)).

Packets that pass XDP enter **Generic Receive Offload (GRO)**, which merges consecutive same-flow TCP (or UDP) segments into a single large `skb` holding multiple page fragments:

```text
  Without GRO (5x cost)       With GRO (1x cost)
  seg seg seg seg seg         ┌───────────────────────┐
   │   │   │   │   │          │ 1 skb, 5 page frags,  │
   ▼   ▼   ▼   ▼   ▼          │ 1 set of TCP/IP hdrs  │
  ip_rcv       x 5            └───────────────────────┘
  tcp_v4_rcv   x 5                        │
  sock lookup  x 5                        ▼
  sock lock    x 5            ip_rcv -> tcp -> lookup x1
```

Per-packet stack work (routing, hash lookup, locking) is fixed; per-byte work is tiny. On a 10 Gbit/s bulk stream, GRO cuts CPU usage by 3–4×. The trade-off is latency: GRO holds packets briefly waiting for mergeable peers, so ultra-low-latency trading systems disable it (`ethtool -K eth0 gro off`). Never confuse GRO with **Large Receive Offload (LRO)**—hardware LRO discards packet header nuances needed for re-segmentation, breaking IP routing and container bridging (Linux automatically disables LRO when forwarding is enabled).

**Socket delivery and the hidden backlog.** `tcp_v4_rcv` hashes the 4-tuple (src IP, src port, dst IP, dst port) against the established socket hash table (`ehash`), falling through to the listener table (`lhash`) for SYNs. If no userspace thread holds the socket lock, softirq inserts in-order bytes into `sk_receive_queue` and out-of-order segments into the Out-of-Order (OFO) red-black tree (replaced a linked list in Linux 4.9 to eliminate quadratic denial-of-service attacks; tracked via `TcpExtTCPOFOQueue` / `TcpExtTCPOFODrop`).

If a userspace thread currently holds the socket lock inside `recvmsg()` or `sendmsg()`, softirq appends arriving packets to **`sk_backlog`**, which `release_sock()` drains when the syscall exits. All three queues share the socket's `sk_rcvbuf` budget (charged in `truesize`, not payload bytes—explored with `epoll` and TCP tuning in [Chapter 12](12-sockets-epoll-tcp-tuning-and-c10m.md)). If `sk_backlog` overflows, `TcpExtTCPBacklogDrop` increments—a silent local drop that looks identical to network loss. And remember: TCP only re-opens its advertised receive window when `recvmsg()` frees the `skb`, which is why a 5 ms JVM GC pause looks like a 5 ms network freeze to the sender.

---

### 3.2 Packet Steering: RSS, RPS, RFS, aRFS & XPS

One core cannot process 10 Gbit/s of small packets, yet TCP demands per-flow ordering and CPU caches punish cross-core bouncing (migrating a hot cache line across sockets costs hundreds of nanoseconds; see [Chapter 2](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)). Linux coordinates five steering mechanisms across three layers:

| Name | Layer | Decides | Primary Knob |
| :--- | :--- | :--- | :--- |
| **RSS** | NIC HW | Which RX queue | `ethtool -X` table |
| **RPS** | Kernel RX | Which CPU runs stack | `rps_cpus` mask |
| **RFS** | Kernel RX | App thread's CPU | `rps_sock_flow_entries` |
| **aRFS** | NIC HW | App CPU's RX queue | `ethtool -K ntuple on` |
| **XPS** | Kernel TX | Which TX queue | `xps_cpus` / `xps_rxqs` |

**Receive Side Scaling (RSS)** runs in NIC silicon. Hardware computes a **Toeplitz hash** over the 4-tuple, takes the low bits, and indexes an **indirection table** pointing to RX queues—each paired with its own MSI-X vector and CPU:

```text
  4-tuple -> Toeplitz Hash -> Indirection Table[128]
                                     │
              ┌──────────────────────┼─────────────┐
              ▼                      ▼             ▼
         RX Queue 0             RX Queue 1    RX Queue N
         MSI-X Vec 0            MSI-X Vec 1   MSI-X Vec N
         CPU Core 0             CPU Core 1    CPU Core N
```

Kernel scaling guidance: allocate one RX queue per **physical core** (benchmarks show hyperthreads add contention without gain), keep the indirection table at least 4× the queue count (~16% imbalance is acceptable), and disable `irqbalance` before pinning `/proc/irq/<n>/smp_affinity_list`.

**Receive Packet Steering (RPS)** is software RSS for NICs with fewer queues than cores. After the hard IRQ, the kernel hashes the packet and sends an Inter-Processor Interrupt (IPI) to enqueue the `skb` onto another CPU's per-CPU backlog (`rps_cpus`). It spreads load at the cost of an IPI and cache-line bounce per batch.

**Receive Flow Steering (RFS)** makes steering application-aware: the kernel records which CPU last called `recvmsg()` on each socket and steers incoming packets for that flow straight to that core so the payload sits warm in its L1/L2 cache. Configure globally and per queue (both round up to powers of two):
- `net.core.rps_sock_flow_entries = 65536` (moderate) or `1048576` (heavy server).
- `/sys/class/net/eth0/queues/rx-N/rps_flow_cnt = rps_sock_flow_entries / num_rx_queues`.

Under RPS/RFS, enable **flow limits** (`net.core.flow_limit_cpu_bitmap`, `flow_limit_table_len` default 4096): once a CPU's backlog passes 50% of `netdev_max_backlog` (recommended 1000 or 10000), the kernel drops packets from elephant flows first so small RPCs survive.

**Accelerated RFS (aRFS)** eliminates the RPS IPI completely. With `CONFIG_RFS_ACCEL`, driver support, and `ethtool -K eth0 ntuple on`, the kernel automatically programs hardware ntuple filters derived from IRQ affinities so the NIC delivers each flow directly to the application CPU's RX queue.

**Transmit Packet Steering (XPS)** is the mirror on egress. Mapping CPUs to dedicated TX queues (`xps_cpus`) eliminates cross-core contention on the TX queue lock and keeps TX completion IRQs on the sending core. For request/response servers, `xps_rxqs` maps *RX queue → TX queue* so replies leave through the core that received the request. To prevent out-of-order transmission, the socket caches its chosen TX queue and only switches when `skb->ooo_okay` is true (zero packets currently in flight).

---

### 3.3 Three Receive Loops: Interrupts, Timers & Busy Polling

Hardware interrupt coalescing (`ethtool -C eth0 rx-usecs 50 rx-frames 64`, or `adaptive-rx on`) batches interrupts by delaying them in the NIC. It is simple, but blunt: it still adds up to 50 µs of wait even when the host is completely idle.

Modern Linux (6.12 / 6.18 / 7.3 LTS and 7.4 mainline) replaces that binary choice with a three-rung degradation ladder:

```text
  Loop 1: Classic Interrupt-Driven (idle / low rate)
    Hard IRQ -> NET_RX_SOFTIRQ -> napi poll()

  Loop 2: Timer-Deferred IRQs (steady medium load)
    gro_flush_timeout timer -> softirq -> napi poll()
    (armed after napi_defer_hard_irqs empty polls;
     hardware IRQ stays masked to prevent storms)

  Loop 3: Socket / epoll Busy Poll (lowest latency)
    epoll_wait() / recvmsg() -> direct napi poll()
    (app thread polls NIC itself; zero IRQ, zero softirq;
     irq_suspend_timeout suppresses IRQs while active)
```

- **Loop 2 (Deferred IRQs):** Setting `napi_defer_hard_irqs` (consecutive empty polls before re-arming IRQ) and `gro_flush_timeout` (nanoseconds before a high-resolution timer re-polls) trades chaotic interrupt storms for a deterministic polling cadence.
- **Loop 3 (Busy Polling):** Set per socket (`SO_BUSY_POLL`, `SO_PREFER_BUSY_POLL`, `SO_BUSY_POLL_BUDGET`) or—better in new code—once per `epoll` instance via `ioctl(epfd, EPIOCSPARAMS, &params)` using `struct epoll_params`. Newer kernels also support `busy-poll` mode for threaded NAPI, dedicating a kernel thread to continuously poll a queue while keeping full Linux TCP and netfilter semantics.
- **Dynamic IRQ Suppression (`irq_suspend_timeout`):** Previously, even a busy-polling app suffered softirq interruptions during brief micro-idles whenever `gro_flush_timeout` expired. Modern kernels solve this via `/sys/class/net/<iface>/queues/rx-<N>/irq_suspend_timeout` (and per-NAPI `netdev-genl` `irq-suspend-timeout`). Pair it with `SO_PREFER_BUSY_POLL` (or `prefer_busy_poll = 1` in `EPIOCSPARAMS`) plus low `gro_flush_timeout` and `napi_defer_hard_irqs`: hardware IRQs stay dynamically suspended while your app actively polls, and automatically fall back to Loop 2 → Loop 1 if your app stalls or goes idle.

| Loop | Mechanism | Tail Latency | CPU Cost |
| :--- | :--- | :--- | :--- |
| **1. Classic** | Hard IRQ + NAPI | Moderate, spiky | Lowest |
| **2. Deferred** | `gro_flush_timeout` | Bounded by timer | Predictable |
| **3. Busy Poll** | `EPIOCSPARAMS` + suspend | Single-digit µs | Burns core |
| **Bypass** | DPDK / `AF_XDP` | ~1 µs (Ch 15) | 100% core |

---

### 3.4 The TX Path, Offloads, Qdiscs & Byte Queue Limits

Calling `sendmsg()` or Netty's `write()` copies payload into `sk_buff`s charged to `sk_sndbuf`. TCP does not transmit immediately; `tcp_write_xmit` sends only what three gates allow:

```text
  Bytes allowed on wire = min(
      cwnd,          // what congestion control allows
      peer rwnd,     // what receiver advertised
      EDT pacing     // what departure timestamp allows
  )
```

When `sk_sndbuf` fills, blocking sockets sleep and non-blocking sockets return `EAGAIN`—triggering `EPOLLOUT` and causing Netty's `ChannelOutboundBuffer` to grow in JVM heap (`isWritable()` drops to false).

**TSO and GSO.** Instead of pushing forty-five 1448-byte packets through IP routing and netfilter, **TCP Segmentation Offload (TSO)** hands the NIC a single `skb` up to 64 KB (`gso_size = 1448`). The card duplicates headers, updates sequence numbers/checksums, and emits Maximum Transmission Unit (MTU, typically 1500-byte) frames. **Generic Segmentation Offload (GSO)** is the software fallback that splits as late as possible right before the driver. **UDP GSO** (`UDP_SEGMENT`) brings the exact same one-traversal economy to QUIC (detailed in [Chapter 12](12-sockets-epoll-tcp-tuning-and-c10m.md)).

Watch the latency math: a 64 KB super-segment takes **64 KB ÷ 10 Gbit/s ≈ 52 µs** on a 10G wire, and **~524 µs** on a 1G wire—head-of-line blocking smaller packets behind it. Ultra-low-latency feeds disable both (`ethtool -K eth0 tso off gso off`).

**Qdiscs and Bufferbloat.** Between IP and the driver sits Traffic Control's **queueing discipline (qdisc)**. Multiqueue NICs use `mq` at the root with one child qdisc per hardware TX queue:

| Qdisc | Behavior | When to Use |
| :--- | :--- | :--- |
| `pfifo_fast` | 3-band priority FIFO | Legacy default |
| `fq_codel` | Flow fairness + CoDel AQM | General server default |
| `fq` | Per-flow pacing (EDT-aware) | BBR, WAN / CDN egress |
| `noqueue` | Zero queueing | Virtual devs, some HFT |

Length-based queues fail across link speeds: 1000 packets is **12 ms** at 1 Gbit/s but **1.2 ms** at 10 Gbit/s. **Controlled Delay (CoDel)** instead tracks *sojourn time*—if the minimum packet wait stays above 5 ms for an interval, it drops packets to signal congestion early.

For Bottleneck Bandwidth and Round-trip propagation time (BBR), use **`fq`**, which enforces **Earliest Departure Time (EDT)** timestamps stamped by TCP. Its defaults (`limit` 10000 packets, `flow_limit` 100, `quantum` 2×MTU, `initial_quantum` 10×MTU) deliberately match RFC 6928's 10-segment initial congestion window so new flows burst cleanly without artificial pacer delay. In container fleets, modern eBPF traffic-control hooks (`tcx`) and `netkit` devices replace legacy `tc` filters and slow `veth` pairs directly on this path (see [Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)).

**Byte Queue Limits (BQL).** Even a perfect qdisc fails if the driver dumps 4096 packets into the NIC TX ring, because hardware descriptors form an unmanaged FIFO invisible to CoDel and `fq`. **BQL** dynamically tracks in-flight *bytes* per TX queue and pauses dequeueing once the ring holds just enough data to keep the wire saturated. Tune under `/sys/class/net/eth0/queues/tx-N/byte_queue_limits/` (`limit`, `limit_min`, `limit_max`, `inflight`, `hold_time`). On latency-critical hosts, cap `limit_max` to tens of kilobytes so the NIC ring never buffers more than a few microseconds of wire time.

**TX completion cleanup.** Reaching the wire does not free `sk_sndbuf`. Memory stays charged to `sk_wmem_alloc` until the NIC fires a TX completion IRQ and NAPI (`NET_TX_SOFTIRQ` / poll cleanup) reaps the descriptors. Delayed completions—from aggressive TX coalescing or a starved core—stall writers even on an idle link (`ss -ti` shows large `notsent` alongside a wide-open `cwnd`). Fix it by aligning TX completions with XPS and trimming TX coalescing.

---

## 4. In Production & Live Inspection

**How real systems tune this path:**
- **CDN & edge (Cloudflare, Fastly):** `fq` qdisc + BBR pacing, XDP DDoS drops before `skb` allocation, and RSS aligned with `SO_REUSEPORT` workers.
- **Hyperscale fleets (Meta, Google):** Pinned threaded NAPI, RFS/aRFS locality so protocol work stays on the application's core, and kernel TLS (kTLS) for zero-copy `sendfile()` with NIC crypto offload.
- **Low-latency trading:** Busy polling (`SO_PREFER_BUSY_POLL` + `irq_suspend_timeout`) with GRO/TSO disabled—or full kernel bypass via `AF_XDP`/DPDK ([Chapter 15](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md)) when single-digit microseconds matter.
- **AI serving clusters (Linux 6.12+):** **devmem TCP** uses NIC header-data split and flow steering to DMA packet payloads straight into GPU memory (`dmabuf`) while keeping TCP headers in the normal kernel stack—eliminating host-RAM PCIe bounces (the userspace equivalent, `io_uring` zero-copy RX, is in [Chapter 13](13-io-uring-and-modern-async-io.md)).

Notice why Linux consistently rejects **TCP Offload Engines (TOE)** in NIC firmware while embracing checksum, RSS, GRO, and TSO/GSO: **offload stateless per-packet math to silicon, keep the stateful TCP machine in patchable software.**

**Live inspection commands:**

```bash
# 1. Inspect NIC rings, queues, coalescing, and offloads
ethtool -g eth0        # RX/TX ring sizes (-G to set)
ethtool -l eth0        # RX/TX queue counts (-L to set)
ethtool -c eth0        # IRQ coalescing (-C to set)
ethtool -k eth0        # GRO, LRO, TSO, GSO, ntuple

# 2. NIC hardware drops & per-queue counters
ethtool -S eth0 | grep -Ei 'drop|miss|err|fifo|no_buf'

# 3. Softirq drops (col 2) and time_squeeze (col 3), hex
cat /proc/net/softnet_stat

# 4. Qdisc stats (drops, overlimits, requeues)
tc -s qdisc show dev eth0

# 5. 60-second kernel stack counter diff (gold standard)
nstat -az > /tmp/a && sleep 60 && nstat -az > /tmp/b
diff -u /tmp/a /tmp/b | grep -Ei \
  'Drop|Prune|Overflow|Squeeze|Retrans'

# 6. Per-socket queue pressure (notsent, cwnd, skmem)
ss -tim state established | head -n 20
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

**Classic production traps:**
1. **`irqbalance` undoing your pinning:** On latency-tuned hosts, `irqbalance` silently migrates MSI-X vectors across NUMA nodes, wrecking RSS and aRFS locality. Stop it and pin `/proc/irq/<n>/smp_affinity_list` explicitly.
2. **LRO on routers or Kubernetes nodes:** Hardware LRO strips header details required for forwarding and container overlay networks. Keep `lro off` and rely on `gro on`.
3. **Hidden TX bufferbloat (`txqueuelen` + unpinned BQL):** Huge legacy `txqueuelen` values paired with `pfifo_fast` or unbounded NIC TX rings add tens of milliseconds of queueing delay under bursty egress. Use `fq_codel` or `fq` and verify BQL `limit_max`.
4. **RPS when hardware RSS already suffices:** Enabling RPS on a modern multiqueue NIC adds unnecessary IPIs and L2 cache misses. And never allocate RSS queues to hyperthread siblings—stick to physical cores.
5. **Enlarging RX rings to fix throughput:** Raising `ethtool -G eth0 rx` only cushions scheduling hiccups and increases worst-case buffer latency. True RX throughput requires more queues/CPUs, GRO, or batching.

**When NOT to over-optimize:** For typical microservices pushing under ~50k packets/s per host, stock Linux defaults (`fq_codel`, BQL, RSS, GRO, TSO) already deliver gigabits at sub-millisecond overhead. Never burn dedicated cores on `SO_BUSY_POLL` or disable GRO/TSO until `softnet_stat`, `ethtool -S`, and `nstat` prove that queue is your actual bottleneck.

**Queue-to-Counter Triage:**

| Queue | Smoking Gun Counter | Command | Primary Lever |
| :--- | :--- | :--- | :--- |
| NIC RX ring | `rx_missed_errors` | `ethtool -S` | `ethtool -G`, more queues |
| Softirq / RPS | Col 2 drop / col 3 squeeze | `softnet_stat` | `netdev_budget`, threaded NAPI |
| Socket RX | `TcpExtTCPBacklogDrop` | `nstat -az` | Faster reader, `tcp_rmem` |
| Qdisc / TX | `dropped` / high `notsent` | `tc -s`, `ss -ti` | `fq`/`fq_codel`, BQL, XPS |

---

## 6. 60-Second Cheat Sheet

- **RX is push, TX is pull:** RX tuning prevents drops (`ethtool -G`, NAPI budget, steering); TX tuning prevents bufferbloat (`fq`/`fq_codel`, BQL, EDT pacing).
- **NAPI stops IRQ storms:** Hard IRQ masks the NIC and schedules `NET_RX_SOFTIRQ`; polling drains up to `netdev_budget` (300 pkts / 2000 µs). Blowing it increments `time_squeeze` and punts to `ksoftirqd`.
- **Threaded NAPI makes networking schedulable:** `echo 1 > /sys/class/net/eth0/threaded` turns invisible softirqs into pinnable `napi/*` threads.
- **Steer to the application's core:** Use RSS (one queue per physical core) + RFS/aRFS on RX and XPS (`xps_cpus` / `xps_rxqs`) on TX to keep `skb` data hot in L1/L2 and avoid lock contention.
- **Three RX loops:** Interrupts (idle) → deferred timers (`napi_defer_hard_irqs` + `gro_flush_timeout`) → busy polling (`EPIOCSPARAMS` + `irq_suspend_timeout` dynamic IRQ suppression).
- **BQL protects your qdisc:** Byte Queue Limits stop the NIC TX ring from becoming an unmanaged FIFO in front of `fq_codel` or `fq`.
- **Triage by diffing counters, not guessing:** Diff `nstat -az`, check `/proc/net/softnet_stat` columns 2–3, inspect `ethtool -S` and `tc -s qdisc`, and fix only the queue that moved.

---

**Previous:** [10. Storage, Page Cache, NVMe & Filesystems](10-storage-page-cache-nvme-and-filesystems.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [12. Sockets, epoll, TCP Tuning & C10M](12-sockets-epoll-tcp-tuning-and-c10m.md)
