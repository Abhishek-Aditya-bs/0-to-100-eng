[← OS Fundamentals Index](../README.md) · Chapter 15 of 21 · Track: eBPF & Kernel Bypass

# 15. Kernel Bypass: DPDK, AF_XDP & SPDK

> **At 100-Gigabit Ethernet line rate with minimum-size frames, a CPU core gets 6.72 ns (~20–27 cycles) per packet — while a single mitigated Linux syscall costs ~700–1,000 cycles.** Kernel bypass reconciles those numbers not by writing cleverer code, but by deleting kernel transitions, buffer copies, interrupts, and protocol layers from the hot path — and forcing you to decide which of Linux's guarantees you can afford to give up.

---

## 1. The Engineering Problem

Start from the wire, not the application. Every Ethernet frame carries 20 bytes of mandatory physical framing on top of its payload: a 7-byte preamble, a 1-byte start-of-frame delimiter, and a 12-byte inter-frame gap. For a minimum legal 64-byte frame, the wire burns `(64 + 20) × 8 = 672` bits per packet:

```text
pps = link_bits_per_sec ÷ ((frame_bytes + 20) × 8)
```

| Link Speed | 64 B Line Rate | ns / pkt | Cycles @ 3 / 4 GHz |
| :--- | :--- | :--- | :--- |
| 1 GbE | 1.49 Mpps | 672.0 ns | ~2,016 / 2,688 |
| 10 GbE | 14.88 Mpps | 67.2 ns | ~202 / 269 |
| 25 GbE | 37.20 Mpps | 26.9 ns | ~81 / 108 |
| 100 GbE | 148.81 Mpps | 6.72 ns | ~20 / 27 |
| 400 GbE | 595.24 Mpps | 1.68 ns | ~5 / 7 |

Now price what a normal Linux socket call spends before your code sees one byte. Every kernel-bypass design targets four concrete taxes:

- **Mode switch:** A bare syscall costs **76–93 ns** without Meltdown/Spectre mitigations and **233–257 ns** (~700–1,000 cycles at 3–4 GHz) with them enabled. Mapping the Virtual Dynamic Shared Object (vDSO) into user space cuts `clock_gettime()` to 13–33 ns — proving the privilege transition itself is the tax. A single `recvmsg()` per packet is **~36× over budget** at 100 GbE.
- **Buffer copy:** 100 Gb/s equals 12.5 GB/s of payload. One kernel-to-user `memcpy` reads 12.5 GB/s and writes 12.5 GB/s, burning **25 GB/s** of memory bandwidth and thrashing caches. Netflix measured 400 Gb/s video serving at ~200 GB/s of RAM bandwidth with copies versus ~100 GB/s zero-copy.
- **Interrupt jitter:** A Network Interface Card (NIC) raising Message Signaled Interrupt eXtended (MSI-X) wakes a hard Interrupt Request (IRQ), schedules a `softirq`, runs New API (NAPI) polling, allocates an `sk_buff`, and wakes a sleeping thread — often on a cold core.
- **Cache and TLB pollution (the hidden killer):** The classic FlexSC study measured a single `pwrite` syscall evicting **373 of 512 L1 data cache lines** and **44 of 64 data Translation Lookaside Buffer (TLB) entries**. Even when the syscall itself took 150 cycles, user-mode instructions per cycle (IPC) plunged from 1.46 to ~0.50 and needed **up to 14,000 cycles** to recover.

Linux's network stack is not badly written; it is multi-tenant, secure, and protocol-complete. Kernel bypass wins when fixed per-packet bookkeeping dominates per-packet useful work — by letting the NIC perform Direct Memory Access (DMA) straight into memory your process owns.

---

## 2. The Mental Model in One Picture

Compare the three architectures by how many kernel layers they delete from the data path:

```text
 KERNEL STACK        AF_XDP (HYBRID)    DPDK (BYPASS)
 ┌──────────────┐    ┌──────────────┐   ┌──────────────┐
 │ App recv()   │    │ App+xsk ring │   │ App+PMD+TCP  │
 └──────┬───────┘    └──────┬───────┘   └──────┬───────┘
  syscall + copy      mmap'd UMEM        mmap'd hugepg
        │             (zero copy)        (no kernel)
 ┌──────┴───────┐           │                  │
 │ Socket / TCP │    ┌──────┴───────┐          │
 │ Netfilter    │    │ XDP program  │          │
 ├──────────────┤    │ (XSKMAP red) │          │
 │ sk_buff alloc│    ├──────────────┤          │
 ├──────────────┤    │ NAPI/softirq │          │
 │ NAPI/softirq │    ├──────────────┤          │
 ├──────────────┤    │ Linux NIC drv│          │
 │ Linux NIC drv│    └──────┬───────┘          │
 └──────┬───────┘           │                  │
        └──── IRQ / NAPI ───┘             100% spin poll
 ═════════════╪═════════════╪══════════════════╪════════
              ▼             ▼                  ▼
                  NIC Hardware (PCIe DMA)
```

Read left to right as progressive deletion. Standard sockets keep everything. **`AF_XDP`** keeps the in-tree NIC driver, device ownership, and selective kernel coexistence, but ejects hot packets before `sk_buff` allocation. **DPDK** removes the kernel from the NIC entirely: a userspace thread spins on the card's hardware rings forever.

State the trade-off honestly up front: full DPDK bypass strips away Linux's TCP/IP stack, `tcpdump`, `ss`, `iptables`/nftables, timeshared CPU scheduling, and even the port's entry in `ip link`.

---

## 3. How It Actually Works

### 3.1 DPDK: PMDs, lcores, Hugepages & Amortization

The **Data Plane Development Kit (DPDK)** is a Linux Foundation suite of userspace NIC drivers and lockless primitives. Production fleets pin to annual Long Term Support (LTS) releases: **DPDK 25.11 LTS** (3-year support, `v26` ABI, `--remap-lcore-ids`, inter-domain DMA, NVIDIA ConnectX-9 `mlx5` support) and **DPDK 26.11 LTS** (adding a lock-free pile library and enhanced VFIO character-device `IOMMUFD` support).

A real DPDK 25.11 benchmark on a Xeon 8490H (turbo off, pinned to **1.9 GHz**, 1 core driving two Intel E810 100 GbE ports) forwards **114.60 Mpps** of 64 B frames (145.05 Mpps at 2.9 GHz turbo). Verify the math: `1,900,000,000 ÷ 114,600,000 = 16.58` → **17 cycles/packet** for both RX and TX (~8 cycles per direction). Four cores running `dpdk-l3fwd` (real IPv4 longest-prefix match) reach 116.37 Mpps at 64 B and full 100 GbE line rate from 128 B up.

Inside an 8-cycle budget, one DRAM miss (~250 cycles), one branch mispredict (~15–20 cycles), or one contended atomic lock is fatal. DPDK's five core mechanisms exist solely to stay inside that budget:

```text
  ┌──────────────────────────────────────────────────────┐
  │ USERSPACE PROCESS (pinned 1:1 to isolated CPUs)      │
  │                                                      │
  │  lcore 2 (spin)   lcore 3 (spin)   lcore 4 (spin)    │
  │  ┌──────────┐     ┌──────────┐     ┌──────────┐      │
  │  │ rx_burst │     │ rx_burst │     │ rx_burst │      │
  │  │ process  │     │ process  │     │ process  │      │
  │  │ tx_burst │     │ tx_burst │     │ tx_burst │      │
  │  └────┬─────┘     └────┬─────┘     └────┬─────┘      │
  │       └────────────────┼────────────────┘            │
  │               Poll Mode Driver (PMD)                 │
  │       ┌────────────────┴────────────────┐            │
  │       │ rte_mempool on 2 MiB / 1 GiB    │            │
  │       │ Hugepages (per-lcore L1 cache   │            │
  │       │ + shared ring of rte_mbuf)      │            │
  │       └────────────────┬────────────────┘            │
  └────────────────────────┼─────────────────────────────┘
                           │ PCIe DMA (IOVA)
                    ┌──────┴───────┐
                    │ NIC RX/TX Qs │
                    └──────────────┘
```

- **Poll Mode Drivers (`PMD`) & Batch Amortization:** A PMD is a vendor NIC driver linked directly into your process. It never registers an IRQ; your pinned logical core (`lcore`) calls `rte_eth_rx_burst(port, q, mbufs, 32)` in an infinite loop. If one ring-tail poll incurs a 250-cycle DRAM stall, batching 32 packets amortizes it to **7.8 cycles/pkt** (3.9 cycles at 64). Modern PMDs also replace scalar per-packet loops with Single Instruction Multiple Data (SIMD) AVX2/AVX-512 vector instructions (DPDK 26.03 retired legacy 128-bit SSE paths from Intel drivers):

```text
 SCALAR PMD LOOP            VECTOR PMD (AVX2 / AVX-512)
 per 1 descriptor:          per 8 descriptors at once:
  load descriptor            1 vector load (8 descs)
  test DD bit -> branch      1 vector compare -> mask
  extract length             branchless shuffle + store
  populate 1 mbuf            8 mbuf writes (prefetched)
  -> ~20-40 cycles/pkt       -> a few cycles/pkt
```

- **Hugepages (2 MiB / 1 GiB):** Standard 4 KiB pages disqualify themselves on TLB coverage and physical contiguity for NIC DMA. For a 4 GiB packet pool:

| Page Size | Pages for 4 GiB | Fits ~1,500-Entry TLB? |
| :--- | :--- | :--- |
| 4 KiB | 1,048,576 | No (~0.1% coverage) |
| 2 MiB | 2,048 | Mostly |
| 1 GiB | 4 | Trivially (zero walks) |

  Reserve hugepages at boot per Non-Uniform Memory Access (NUMA) node before memory fragments (see [Chapter 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md) and [Chapter 04](../01-hardware-and-memory/04-allocators-fragmentation-and-numa.md)); DPDK 26.07's `--pagesz-mem` caps memory per page size on mixed hosts.
- **Zero-`malloc` `rte_mempool` & `rte_mbuf`:** At startup, DPDK carves cache-line-aligned `rte_mbuf` descriptors from hugepages into an `rte_mempool`. Each `lcore` keeps a lock-free private L1 cache of free mbufs — exactly like jemalloc thread caches or Netty's `PooledByteBufAllocator` — touching the shared backing ring only in bulk refills.
- **Lockless `rte_ring` Pipelines:** Run-to-completion keeps one packet on one core for peak cache locality. When stages differ in cost, `lcore`s pass mbuf pointers through bounded lock-free `rte_ring` queues (the C cousin of the LMAX Disruptor; see [Chapter 09](../02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md)).

### 3.2 VFIO & the IOMMU: Sandboxing Userspace DMA

Handing a PCIe NIC's Base Address Register (BAR) to userspace raises an immediate security flaw: any process that programs a DMA engine can instruct the card to overwrite kernel memory. Legacy Linux drivers like `uio_pci_generic` and out-of-tree `igb_uio` had zero protection against this.

Hardware solves it with the **Input-Output Memory Management Unit (IOMMU)** (Intel VT-d, AMD-Vi) — a device-side MMU that translates I/O Virtual Addresses (IOVAs) emitted by PCIe cards through per-device page tables:

```text
  CPU Side                     Device Side
 ┌──────────┐                 ┌───────────┐
 │ App Code │                 │  NIC DMA  │
 └────┬─────┘                 └─────┬─────┘
  Virtual Addr                   IOVA Addr
 ┌────┴─────┐                 ┌─────┴─────┐
 │ CPU MMU  │                 │   IOMMU   │
 └────┬─────┘                 └─────┬─────┘
      │ Physical                    │ Physical (checked)
      └──────────────┬──────────────┘
                ┌────┴────┐
                │ Host RAM│ (ONLY pinned pages)
                └─────────┘
```

**Virtual Function I/O (VFIO)** (`vfio-pci`) is the kernel framework that binds the NIC, programs its IOMMU page tables, and exposes registers safely to an unprivileged userspace process. **DPDK 26.11 LTS** extends this with modern **VFIO character-device (`IOMMUFD`)** support, replacing legacy `/dev/vfio/<group>` containers with cleaner per-device descriptors ideal for containers and multi-tenant hosts.

| Driver Binding | IOMMU Sandboxed | Production Status |
| :--- | :--- | :--- |
| `vfio-pci` / `IOMMUFD` | Yes (full) | Recommended default |
| `vfio-pci` no-IOMMU | No | Dev/lab only (`unsafe`) |
| `uio_pci_generic` | No | Legacy; no SR-IOV VFs |
| `igb_uio` | No | Out-of-tree (~5% faster) |

In boot arguments, `intel_iommu=on iommu=pt` enables IOMMU isolation for VFIO-bound devices while letting standard kernel devices pass DMA through untranslated without translation overhead.

### 3.3 AF_XDP: The In-Kernel Middle Ground

Stealing an entire NIC from Linux breaks SSH, ARP, routing daemons, and Kubernetes pods sharing one host port. **Address Family eXpress Data Path (`AF_XDP`)** keeps the in-tree kernel NIC driver and steers only selected flows straight into userspace via an eBPF XDP program (`bpf_redirect_map` into an **`XSKMAP`**; see [Chapter 14](14-ebpf-xdp-and-kernel-observability.md)).

The application registers one contiguous **User Memory (`UMEM`)** buffer split into equal-sized frames (2 KiB or 4 KiB) and communicates with the driver through four lockless, `mmap`-shared single-producer/single-consumer rings:

```text
  ┌──────────────────────────────────────────────────────┐
  │ USERSPACE                                            │
  │  UMEM frames: [ f0 | f1 | f2 | f3 | f4 | f5 | ... ]  │
  │                                                      │
  │   FILL ring ── "empty frames for NIC" ────────┐      │
  │   RX ring   ◄─ "frames with RX packets" ──────┤      │
  │   TX ring   ── "frames ready to send" ────────┤      │
  │   COMP ring ◄─ "TX done; frame yours again" ──┤      │
  └───────────────────────────────────────────────┼──────┘
  ┌───────────────────────────────────────────────┼──────┐
  │ KERNEL (in-tree NIC driver + XDP)             │      │
  │   XDP prog ──► XSKMAP (hot queues) ───────────┘      │
  │         └──► XDP_PASS (SSH, ARP, control → Linux)    │
  └────────────────────────┬─────────────────────────────┘
                           │ Zero-copy DMA into UMEM
                      ┌────┴────┐
                      │   NIC   │
                      └─────────┘
```

Treat the four rings as an **ownership protocol**: Fill hands empty frames to the kernel, RX hands filled frames back; TX hands outbound frames down, and Completion returns buffer ownership (not remote delivery confirmation).

Two details separate fast `AF_XDP` from broken `AF_XDP`:
- **Zero-copy (`XDP_ZEROCOPY`) vs Copy (`XDP_COPY`):** If you omit explicit bind flags and the NIC driver lacks native zero-copy support, Linux **silently falls back to `XDP_COPY`**, running 5–10× slower with zero warnings. Always pass `XDP_ZEROCOPY` so misconfiguration fails loudly. Note also that XDP's one-packet-per-4 KiB-page rule caps zero-copy Maximum Transmission Unit (MTU) around ~3,520 B minus headroom.
- **Avoid syscalls without burning a core:** Always bind with `XDP_USE_NEED_WAKEUP`. Your app checks a shared flag and invokes a syscall **only** when the kernel explicitly asks for a refill or TX kick. Pair with `SO_PREFER_BUSY_POLL` and sysfs `napi_defer_hard_irqs` / `gro_flush_timeout` to suppress interrupt jitter:

```c
/* Common TX path: zero syscalls unless kernel asks */
if (xsk_ring_prod__needs_wakeup(&tx_ring))
    sendto(fd, NULL, 0, MSG_DONTWAIT, NULL, 0);
```

**Honest DPDK vs `AF_XDP` benchmark:** In Karlsson & Töpel's foundational comparison (40 GbE Intel `i40e`, Meltdown/Spectre mitigations ON), vectorized DPDK crushed single-core `AF_XDP` on synthetic packet dropping (`rxdrop`: **73.0 vs 30.4 Mpps**). Yet on **`l2fwd`** — the only test that actually reads and swaps MAC headers — the gap collapsed to **22.5 vs 22.4 Mpps** (16.4 Mpps single-core poll vs 20.0 DPDK scalar). The moment your service parses a header, hashes a 5-tuple, or touches state, payload memory latency dominates and descriptor overhead stops deciding the winner.

| Dimension | DPDK (`vfio-pci`) | `AF_XDP` (Zero-Copy) |
| :--- | :--- | :--- |
| Peak 64 B PPS | Highest (vector PMDs) | Near-DPDK when touching data |
| NIC Ownership | Exclusive; gone from OS | Shared per-queue via XSKMAP |
| Control Traffic | Must build tap/KNI path | SSH/ARP stay in Linux stack |
| Cloud / K8s Ops | Needs IOMMU + PMD | Native via K8s device plugin |

Better yet, DPDK ships a `net_af_xdp` PMD: you can develop and deploy on `AF_XDP` inside normal Linux hosts, and migrate the same binary to `vfio-pci` only if measurements demand it.

### 3.4 Storage Bypass (SPDK), Vendor Fast Paths & Owning TCP/IP

**Storage bypass (`SPDK`):** Non-Volatile Memory Express (NVMe) SSDs deliver millions of IOPS at sub-100 µs latency, where Linux's Virtual Filesystem (VFS), page cache, `bio` allocation, and block IRQs become the same per-I/O tax. The **Storage Performance Development Kit (SPDK)** binds NVMe drives to `vfio-pci` and polls PCIe queues directly from userspace:

```text
  KERNEL NVMe PATH           SPDK USERSPACE PATH
  ┌──────────────┐           ┌──────────────┐
  │ App pread()  │           │ App (polled) │
  ├──────────────┤           │ spdk_nvme_*  │
  │ VFS+PageCache│           └──────┬───────┘
  ├──────────────┤                  │
  │ FS + Block   │           (no VFS, FS, page
  │ bio / sched  │            cache, or IRQs)
  ├──────────────┤                  │
  │ nvme driver  │                  │
  └──────┬───────┘                  │
         │ IRQ                      │ MMIO poll
    ┌────┴─────┐               ┌────┴─────┐
    │ NVMe SSD │               │ NVMe SSD │
    └──────────┘               └──────────┘
```

SPDK dominates **storage targets** — NVMe over Fabrics (NVMe-oF), `vhost-user` virtual disks, and Ceph BlueStore. For normal backend applications, however, SPDK throws away filesystems, permissions, and snapshots; **`io_uring` with `IOPOLL` and `IORING_OP_URING_CMD` passthrough** (see [Chapter 13](../03-storage-and-networking/13-io-uring-and-modern-async-io.md)) eliminates syscall overhead while preserving the kernel storage stack.

**Vendor sub-microsecond stacks:** DPDK optimizes for packets per second; electronic trading optimizes for single-packet wire-to-wire latency. AMD/Solarflare **OpenOnload** (`LD_PRELOAD` intercepting POSIX sockets with zero code changes), **TCPDirect**, and raw Layer-2 **`ef_vi`** — alongside NVIDIA **XLIO** and BlueField Data Processing Units (DPUs) — form the latency ladder just above Field-Programmable Gate Arrays (FPGAs):

```text
  Slowest                                       Fastest
  Kernel IRQ ─► Busy Poll ─► AF_XDP ─► DPDK ─► Onload
                                                  │
                       FPGA ◄─ ef_vi ◄─ TCPDirect ┘
```

We unpack that entire trading wire-to-trade path in [Chapter 19](../06-low-latency-labs-and-drills/19-hft-networking-wire-to-trade.md).

**Owning TCP/IP:** Raw bypass hands you Ethernet frames — no ARP, IP fragmentation, congestion control, or retransmissions. Writing stateless UDP (~500 lines) is fine; writing RFC-compliant TCP is a multi-year trap. Production teams adopt an existing userspace stack:

| Stack | Architecture | Production Adoption |
| :--- | :--- | :--- |
| **F-Stack** | FreeBSD TCP/IP on DPDK | Tencent Cloud DNS / COS |
| **Seastar** | Shared-nothing C++ TCP | ScyllaDB |
| **FD.io VPP** | Vector forwarding graph | Telco 5G UPF / NFV |

---

## 4. In Production & Live Inspection

Real fleets split along clear economic lines:

- **Telco 5G User Plane Function (UPF) & NFV:** DPDK and FD.io VPP push commodity servers to multi-hundred-gigabit routing line rate.
- **L4 Load Balancers & Cloud-Native Edges:** Meta's Katran and Cloudflare use XDP/`AF_XDP` so control-plane daemons coexist on the same NIC. In modern Kubernetes fleets, **`AF_XDP`** runs inside **unprivileged pods** via AF_XDP device plugins, eBPF map pinning, and Cilium.
- **Hyperscale Cloud Switching (AWS Nitro, NVIDIA BlueField):** Rather than burn host CPU cores spinning a DPDK vSwitch, hyperscalers offloaded overlay networking onto dedicated DPU silicon.
- **The Netflix Counter-Example:** Netflix serves **731 Gb/s** of TLS video from a **single FreeBSD host with zero kernel bypass**, using `sendfile(2)`, kernel TLS, and NIC crypto offload. Large video frames yield low PPS, so per-packet kernel overhead amortizes away; memory and PCIe bandwidth are the real bottleneck, which bypass does not fix.

**How Linux 6.12–7.4 Fights Back:** Modern kernels have absorbed most bypass tricks without forfeiting TCP or observability:
- **`io_uring` Zero-Copy RX (`ZCRX`):** Streams payloads directly into app-registered memory (up to **32 KiB buffers**, cutting CPU ~30% vs 4 KiB) with zero syscalls and zero copies — while keeping Linux TCP and netfilter.
- **`devmem TCP` (6.12+):** DMAs TCP payloads straight into GPU or accelerator device memory, bypassing host RAM for AI cluster traffic.
- **NAPI `irq_suspend_timeout` & Threaded NAPI:** Adaptive polling keeps IRQs masked while `epoll_wait` stays busy and re-arms them when idle, delivering near-bypass tail latency without 100% idle CPU burn.
- **`netkit` & Hardware Queue Leasing:** Lets containers lease native physical NIC queues for zero-copy `AF_XDP` and memory providers instead of paying `veth` hop overhead.

**Live Inspection & Host Verification Commands:**

```bash
# 1. Inspect NIC driver bindings (kernel vs vfio-pci)
dpdk-devbind.py --status

# 2. Check hugepage allocation per NUMA node
dpdk-hugepages.py -s
grep -H . /sys/devices/system/node/node*/hugepages/*/nr_*

# 3. Verify PCIe NUMA node, active driver & IOMMU groups
lspci -vv -s 0000:3b:00.0 | grep -E 'Kernel driver|NUMA'
ls /sys/kernel/iommu_groups/*/devices/

# 4. Watch NIC hardware drops & XDP redirect counters
ethtool -S eth0 | grep -iE 'rx_missed|no_dma|xdp|drop'

# 5. Verify attached XDP programs and XSKMAP entries
bpftool net show
bpftool map show

# 6. Tune AF_XDP NAPI interrupt deferral on eth0
echo 2      > /sys/class/net/eth0/napi_defer_hard_irqs
echo 200000 > /sys/class/net/eth0/gro_flush_timeout
```

Dedicated DPDK hosts also isolate cores at boot so Linux never schedules timers or Read-Copy-Update (RCU) callbacks onto spinning `lcore`s (full methodology in [Chapter 20](../06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md)):

```text
default_hugepagesz=1G hugepagesz=1G hugepages=16
intel_iommu=on iommu=pt isolcpus=1-21 nohz_full=1-21
rcu_nocbs=1-21 idle=poll processor.max_cstate=0
nmi_watchdog=0 nosoftlockup numa_balancing=disable
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Most services considering kernel bypass should not adopt it. Walk this escalation ladder before touching DPDK:

1. **Profile first** (`perf`, `ss -i`, `ethtool -S`, `/proc/net/softnet_stat`). If CPU goes to JSON, GC, TLS handshakes, or DB queries, bypass helps 0%.
2. **Fix kernel hygiene:** Pin NIC IRQs and app threads to the **same NUMA node**, size Receive Side Scaling (RSS) queues, and enable GRO/TSO offloads.
3. **Batch & adapt:** Use `recvmmsg` or `io_uring` (`ZCRX`), then enable `SO_PREFER_BUSY_POLL` and NAPI `irq_suspend_timeout`.
4. **Drop/steer at driver layer:** Use XDP for DDoS or L4 load balancing.
5. **Only then** adopt `AF_XDP` for hot queues — and **only if still short**, dedicate a NIC to DPDK.

**Disqualifying "When NOT to Bypass" Checklist:**
- **Large bulk frames (1,500–9,000 B):** Low PPS makes kernel overhead negligible (Netflix proof).
- **Bursty or low-utilization traffic:** Spinning `lcore`s burn 100% CPU and cloud bill even at 3% link load.
- **Need full RFC TCP without maintaining a stack:** Adopting raw DPDK forces you to own security patches, congestion control, and edge-case bugs in C.
- **No PMD or IOMMU on target VMs:** Cloud vNICs and firmware lock-in turn upgrades into operational nightmares.

**Production Failure Modes & Triage:**

| Symptom | Usual Root Cause | Triage / Fix |
| :--- | :--- | :--- |
| `AF_XDP` 5–10× slow | Silent `XDP_COPY` fallback | Bind with `XDP_ZEROCOPY` |
| RX packets never arrive | Missing XDP / empty `XSKMAP` | Check `bpftool net/map` |
| `tcpdump` blind; `top` 100% | NIC on `vfio-pci` (expected) | Use `dpdk-telemetry.py` |
| Drops after DPDK bump | 26.07 exact mempool cache | Double cache; check `xstats` |
| Periodic µs spikes | Kernel thread / C-state | Verify `isolcpus` + `nohz` |

Note two specific DPDK operational shifts: **DPDK 25.11** removed legacy per-queue `rte_eth_stats` fields in favor of `xstats` (and added opt-in `mbuf` leak history tracking), while **DPDK 26.07** tightened mempool cache flush/refill sizing so pipelined RX/TX apps may need to double their configured cache size to avoid a silent 10% throughput drop.

---

## 6. 60-Second Cheat Sheet

- **100 GbE 64 B math forces bypass:** 148.81 Mpps = **6.72 ns (~20–27 cycles/pkt)** versus **~700–1,000 cycles** for one mitigated syscall and **up to 14,000 cycles** of L1/TLB pollution recovery.
- **DPDK hits 17 cycles/pkt via 4 primitives:** Zero-IRQ Poll Mode Drivers (`PMD`), 32-packet SIMD bursts, 2 MiB / 1 GiB hugepages (TLB + DMA contiguity), and per-`lcore` lockless `rte_mempool` caches.
- **VFIO + IOMMU (`IOMMUFD`) makes bypass safe:** Per-device IOMMU page tables sandbox NIC DMA; never deploy `uio_pci_generic` or no-IOMMU mode in production.
- **`AF_XDP` is the cloud-native sweet spot:** Shared `UMEM` + 4 rings (Fill, RX, TX, Completion) + `XSKMAP` steer hot queues zero-copy while keeping SSH, ARP, and Kubernetes tooling intact — always pass `XDP_ZEROCOPY` and `XDP_USE_NEED_WAKEUP`.
- **Payload work closes the gap:** DPDK beats `AF_XDP` 2.4× on no-touch `rxdrop`, yet ties (`22.5 vs 22.4 Mpps`) once code actually edits headers (`l2fwd`).
- **Storage & TCP rules:** Use **SPDK** for NVMe storage targets (`io_uring` for apps); never hand-roll TCP (pick **F-Stack**, **Seastar**, **VPP**, or vendor **OpenOnload**).
- **Linux 6.12–7.4 narrowed the gap:** Check `io_uring` `ZCRX`, `devmem TCP`, NAPI `irq_suspend_timeout`, and `AF_XDP` queue leasing before sacrificing `tcpdump` and 100% dedicated cores.

---

**Previous:** [14. eBPF, XDP & Kernel Observability](14-ebpf-xdp-and-kernel-observability.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [16. Boot, IPC & Linux Security Primitives](../05-isolation-time-and-tracing/16-boot-ipc-and-linux-security-primitives.md)
