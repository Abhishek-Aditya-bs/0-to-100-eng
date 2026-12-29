[← OS Fundamentals Index](../README.md) · Chapter 01 of 21 · Track: Hardware & Memory Floor

# 01. The OS Mental Model & Cost Ladder

> **An operating system is not magic under your code — it is a cost model with a physical shape.** Core identity: `latency = work + interference`. Your profiler shows the first term; your p99.9 tail lives in the second. Memorize this machine map and cost ladder, and you can predict within an order of magnitude where every microsecond of tail latency goes.

---

## 1. The Engineering Problem

Imagine a Spring Boot microservice on Linux. Median latency (p50) is 4 ms, but 99th-percentile latency (p99) spikes to 180 ms. Every dashboard is green: CPU sits at 35%, heap is flat, Z Garbage Collector (ZGC) pauses stay sub-millisecond, PostgreSQL answers in 2 ms, and Kafka consumer lag is zero.

Nothing in your application stack trace explains the 176 ms gap. It lives below your runtime, where Application Performance Monitoring (APM) agents and Java Flight Recorder (JFR) are mostly blind:

| Physical Event | Why APM & JFR Miss It |
| :--- | :--- |
| Thread descheduled mid-request | Billed as "time in method" |
| Remote Non-Uniform Memory Access (NUMA) | Same instruction, ~2× slower |
| Major page fault hits disk | Looks like a slow memory load |
| Network Interrupt Request (IRQ) hits core | Stolen microseconds, no stack |
| Cache line bounces between cores | Slow atomics, no lock shown |
| Core wakes from deep sleep (C6 state) | Invisible wake-up stall |

Your program does not run on an abstract computer. It runs as instructions on one of hundreds of cores, across a five-level memory hierarchy, preempted by kernel code, interrupted by hardware devices, inside a virtual address space that hides where bytes physically sit.

Three hardware shifts make this physics unavoidable today (late-2026 baseline: Linux **7.4** mainline; **6.12**, **6.18**, and **7.3** Long-Term Support (LTS) kernels — note that 6.19 → 7.0 in April 2026 was minor-number hygiene, not a rewrite; **JDK 25 LTS** and **JDK 27**):

- **Core counts exploded:** AMD EPYC Turin (Zen 5) and Venice (Zen 6, up to **256 cores/socket**) and Intel Xeon 6 (Granite Rapids up to 128 P-cores; Clearwater Forest E-cores) make cross-core coordination the dominant cost.
- **Storage got ~1,000× faster:** Modern flash moved the bottleneck from the drive to the software I/O path.
- **CPU security mitigations repriced the kernel door:** Post-Spectre/Meltdown fixes made every user-to-kernel transition roughly **3× slower**.

---

## 2. The Mental Model in One Picture

Read this diagram top-to-bottom as **getting physically farther from the CPU core — and therefore slower**:

```text
+--------------------------------------------------------+
| USER SPACE (x86-64 Ring 3 / ARM64 EL0 — unprivileged)  |
|  JVM heap | Netty | Redis | glibc | Tokio              |
|  MAY: arithmetic, loads/stores in own virtual pages    |
|  NO : devices, page tables, masking IRQs, other procs  |
+---------------------------+----------------------------+
                            |
        THE ONE DOOR: syscall / fault / IRQ / IPI
                            v
+--------------------------------------------------------+
| KERNEL SPACE (Ring 0 / EL1 — full hardware privilege)  |
|  EEVDF scheduler | VFS | TCP/IP | block | drivers      |
|  page tables | IRQ handlers | eBPF | io_uring          |
+---------------------------+----------------------------+
         (runs on YOUR core, usually on YOUR thread)
                            v
+--------------------------------------------------------+
| HARDWARE SILICON & BUSES                               |
|  +--- CORE 0 ---+  +--- CORE 1 ---+  ..up to 256/sock  |
|  | regs  ~0.3ns |  | regs  ~0.3ns |                    |
|  | L1d/i  ~1 ns |  | L1d/i  ~1 ns |  32-64 KB          |
|  | L2     ~4 ns |  | L2     ~4 ns |  1-3 MB            |
|  +------+-------+  +------+-------+                    |
|         +--------+--------+                            |
|                  v                                     |
|  [ L3 / Last-Level Cache (LLC) 32-1024 MB : 15-30 ns ] |
|                  v                                     |
|  [ Memory Controller + Local DDR5 DRAM    : 70-110ns ] |
|          |                       | cross-socket link   |
|          |                       v                     |
|          |           [ Remote NUMA DRAM : 130-200 ns ] |
|          v                                             |
|  [ PCIe Gen5/Gen6 Root + CXL Memory (+~200 ns)       ] |
|     |                   |                   |          |
|     v                   v                   v          |
|  [ NVMe SSD ]    [ NIC 25-800G ]      [ GPU / Accel ]  |
|  [ 10-80 us ]    [ DMA + IRQ   ]                       |
+--------------------------------------------------------+
```

Notice what is **missing**: there is no box labeled "the OS running over there." **The kernel has no separate threads for your work.** When you call `read()`, your own thread escalates privilege and runs kernel instructions on the same core, with the same caches, then returns. Treat the kernel as a *privileged library you jump into*, not a remote service.

Every chapter in this series zooms into one of three physical distances:
1. **Data to core** — caches, virtual memory, allocators, and NUMA ([Chapters 02–04](02-cpu-caches-coherence-and-data-layout.md)).
2. **Thread to CPU** — tasks, syscalls, Earliest Eligible Virtual Deadline First (EEVDF) scheduling, memory barriers, and lock-free rings ([Chapters 05–09](../02-kernel-and-concurrency/05-tasks-clone-fork-and-containers.md)).
3. **Bytes to wire or disk** — Virtual File System (VFS), Peripheral Component Interconnect Express (PCIe) buses, Non-Volatile Memory Express (NVMe) drives, Network Interface Card (NIC) Direct Memory Access (DMA), sockets, and `io_uring` ([Chapters 10–13](../03-storage-and-networking/10-storage-page-cache-nvme-and-filesystems.md)).

---

## 3. How It Actually Works

### 3.1 Privilege Rings, Virtual Memory & Mode vs. Context Switch

Hardware enforces the user/kernel split via privilege levels checked on every memory access: Ring 3 (user) and Ring 0 (kernel) on x86-64, or Exception Levels EL0 and EL1 on ARM64 (such as AWS Graviton). Exactly four doors cross into Ring 0:

```text
+------------ THE FOUR DOORS INTO THE KERNEL ------------+
| 1. SYSCALL  Voluntary, sync    read(), sendmsg()       |
| 2. FAULT    Involuntary, sync  page fault, div-by-0    |
| 3. IRQ      Async, external    NIC RX, NVMe done, tick |
| 4. IPI      Cross-core poke    TLB shootdown, resched  |
+--------------------------------------------------------+
```

An Inter-Processor Interrupt (IPI) lets one core interrupt another — most famously for a Translation Lookaside Buffer (TLB) shootdown when a page mapping changes and peer cores must invalidate cached address translations ([Chapter 03](03-virtual-memory-tlb-and-paging.md)).

Each process gets a private **virtual address space** mapping virtual pointers to physical Dual In-line Memory Module (DIMM) bytes — think of it as a per-process `ThreadLocal` view of RAM. The kernel sits mapped at the top of every address space marked *supervisor-only*, so a Ring 3 read faults immediately.

Correct two common myths early:
- **"Kernel code cannot be preempted."** False since Linux 2.6. Modern kernels (6.12+) ship `PREEMPT_LAZY`, combining low-latency preemption with high throughput.
- **"Every syscall is a context switch."** False, and conflating them misguides tuning ([Chapter 06](../02-kernel-and-concurrency/06-syscalls-interrupts-and-context-switches.md)):

```text
MODE SWITCH (syscall)        CONTEXT SWITCH (scheduler)
---------------------        --------------------------
Same thread & same core      Different thread (maybe core)
L1/L2 caches stay warm       Caches go cold
Same page tables (+KPTI)     Page tables swapped
~75 - 260 ns                 ~1 - 3 us all-in
```

### 3.2 What a Syscall Really Costs & The Four Escape Hatches

A syscall is a controlled privilege escalation with a full hardware security checklist attached. Here is the minimal x86-64 path for `getpid()`:

```text
USER SPACE                 KERNEL SPACE
----------                 ------------
mov rax, 39 ; getpid
syscall -----------------> Save RIP->RCX, RFLAGS->R11
                           Load RIP from MSR LSTAR; Ring 0
                           swapgs (per-CPU base) + kstack
                           [KPTI] CR3 -> kernel pgtables
                           [Spectre v2] IBRS / retpoline
                           Push pt_regs; [seccomp] BPF chk
                           sys_call_table[rax]() -> work
                           Restore regs; [KPTI] CR3 -> usr
                           [MDS] VERW (scrub CPU buffers)
                           swapgs
<------------------------- sysretq (return value in rax)
```

Those security steps explain modern syscall pricing:
- **Kernel Page-Table Isolation (KPTI)** mitigates Meltdown by swapping the page-table base register (`CR3`) on entry/exit (hardware Process Context ID (PCID) tags avoid a full TLB flush).
- **Indirect Branch Restricted Speculation (IBRS) / retpoline** defends against Spectre v2 branch-predictor poisoning.
- **Microarchitectural Data Sampling (MDS)** mitigation executes `VERW` on exit to scrub internal CPU buffers.
- **Secure Computing (`seccomp`)** runs a Berkeley Packet Filter (BPF) bytecode check on every syscall number — on by default in Docker, Kubernetes, and hardened `systemd` units.

Measured minimal syscall cost (`getuid`/`close`, `gms.tf` benchmark across 15 hosts):

| CPU Silicon | Mitigations | Cost per Syscall |
| :--- | :--- | :--- |
| Xeon Gold 6256 @ 4.1 GHz | Off | ~76–93 ns |
| Xeon Gold 6256 (same chip) | On | ~233–257 ns |
| Core i7-6600U | On | ~231–262 ns |
| Xeon E5-2690 (Sandy Bridge) | On | ~620–668 ns |

Budget **~250 ns** as the mitigated floor — the cost of opening the door *before* any kernel work happens.

**Honest syscall-tax math:** If a request issues `S` syscalls costing `c` each alongside `W` seconds of application work:
`tax = (S × c) ÷ (S × c + W)`

Take a Netty/WebFlux request doing `S = 12` syscalls (`epoll_wait`, socket `read`/`write`, Redis `write`/`read`, `futex`, `clock_gettime`) at `c = 250 ns` → **3 us** of door tax:
- `W = 300 us` (JSON-heavy API): `3 ÷ 303 ≈ 1%` → ignore it.
- `W = 12 us` (hot cache path): `3 ÷ 15 = 20%` → matters.
- `W = 2 us` (High-Frequency Trading (HFT) tick-to-trade): `3 ÷ 5 = 60%` → fatal.

At 50,000 req/s on one host, `50,000 × 12 × 250 ns = 0.15` CPU-seconds/second (15% of one core burned strictly on door crossings, showing up as jitter).

Every systems optimization uses one of **four escape hatches** (exact same shape as Kafka's `linger.ms`/`batch.size`, local compacted stores, and broker filters):

| Move | Mechanism | Concrete Example |
| :--- | :--- | :--- |
| **Amortise** | 1 syscall carries N ops | `io_uring` batching ([Ch 13](../03-storage-and-networking/13-io-uring-and-modern-async-io.md)) |
| **Eliminate** | Stay in user space | vDSO (~22 ns), DPDK ([Ch 15](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md)) |
| **Relocate** | Run logic in kernel | eBPF / XDP hooks ([Ch 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)) |
| **Map** | Share memory directly | `mmap`, lock-free rings ([Ch 09](../02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md)) |

Here the virtual Dynamic Shared Object (vDSO) maps a kernel page into user space so `clock_gettime` runs in ~20–25 ns ([Chapter 18](../05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md)), the Data Plane Development Kit (DPDK) drives NICs from user space, and extended BPF (eBPF) with eXpress Data Path (XDP) runs verified bytecode inside the kernel.

### 3.3 Interrupts vs. Polling: Two Worldviews & Livelock

When a NIC or NVMe drive finishes work, the CPU learns in one of two ways:

```text
INTERRUPT ("doorbell")       POLLING ("spin at window")
----------------------       --------------------------
CPU runs other work          CPU checks: ready yet?
  |                            |--> no: check again
Device raises IRQ              |--> no: check again
  |                            +--> YES: handle now!
Flush pipe, save, softirq
  |                          Cost: ~0 extra latency,
Scheduler wakes thread             100% of a core forever
Cost: ~1-5 us wake,
      ~0 idle CPU (C-states)
```

Interrupts win at low event rates and let idle cores enter deep low-power C-states. They collapse under flood. Suppose one interrupt (flush + handler + deferred software interrupt (`softirq`) + wakeup) costs `c_irq ≈ 1.5 us`:
`cpu_fraction = rate × c_irq`
- At 100,000 packets/sec (pps): `100,000 × 1.5 us = 0.15` (15% of a core).
- At 666,000 pps: `666,000 × 1.5 us ≈ 1.0` — an entire core burned just *noticing* packets before reading a single byte. A 100GbE NIC at minimum frame size hits ~148M pps.

The catastrophic failure mode is **livelock**: at 100% CPU in interrupt handlers, the threads meant to drain queues never run, so queues stay full, interrupts never stop, and throughput drops to **zero**.

Linux's real-world answer is a hybrid called **New API (NAPI)** ([Chapter 11](../03-storage-and-networking/11-network-rx-tx-path-napi-and-steering.md)): take the *first* IRQ, disable further IRQs on that queue, and poll until empty or `netdev_budget` (300 packets default) expires, then re-arm IRQs. The block layer uses the same hybrid polling for NVMe.

| Mode | Wake Latency | Idle CPU | Where Used |
| :--- | :--- | :--- | :--- |
| Pure interrupt | ~1–5 us | ~0% | Slow devices, keyboards |
| NAPI hybrid | ~1–5 us → ~0 | ~0% | Default Linux NIC RX |
| Kernel busy-poll | Sub-us | High | `SO_BUSY_POLL` sockets |
| User-space poll | Sub-us | 100%/core | DPDK, HFT gateways |

This exact trade-off governs `BlockingQueue.take()` (park, pay wakeup) vs. LMAX Disruptor busy-spin, Kafka `poll()`, and Java's `Thread.onSpinWait()` spin-then-park locks. **Blocking trades latency for CPU; spinning trades CPU for latency.**

### 3.4 The Late-2026 Latency Cost Ladder

Log-scale overview (notice the inversion in the middle):

```text
   1 ns  | L1d cache hit
   4 ns  | L2 cache hit
  20 ns  | L3 / LLC hit
 100 ns  | Local DDR5 DRAM  <-- wall most services hit
 250 ns  | Syscall (mitigated)
   2 us  | Thread context switch
   5 us  | In-rack RTT via RDMA <-- beats local NVMe!
  20 us  | Enterprise NVMe 4 KiB random read
  50 us  | In-rack RTT via kernel TCP
  70 ms  | London <-> New York (speed of light in fiber)
```

Full calibrated numbers with a **1 ns = 1 second** human-scale conversion:

| Core, Cache & Memory | Typical (2026) | If 1 ns = 1 s |
| :--- | :--- | :--- |
| CPU register access | ~0.3 ns | 0.3 sec |
| L1 data cache hit (4–5 cycles) | ~1 ns | 1 sec |
| L2 cache hit (14–20 cycles) | ~4 ns | 4 sec |
| Branch mispredict (15–20 cyc) | ~5 ns | 5 sec |
| L3 / LLC hit (40–80 cycles) | ~15–30 ns | 15–30 sec |
| Uncontended Compare-And-Swap (CAS) | ~15–20 ns | ~18 sec |
| Cache line from another core | ~40–80 ns | ~1 min |
| Local DDR5 DRAM (load-to-use) | ~70–110 ns | ~1.5 min |
| Remote NUMA DRAM (cross-socket) | ~130–200 ns | ~3 min |
| Compute Express Link (CXL) RAM | local + ~200 ns | ~5 min |

| Kernel, Threads & Off-Socket I/O | Typical (2026) | If 1 ns = 1 s |
| :--- | :--- | :--- |
| `clock_gettime` via vDSO | ~20–25 ns | ~22 sec |
| Minimal syscall (mitigations off/on) | ~85 / ~250 ns | ~1.5 / ~4 min |
| Minor page fault (no disk I/O) | ~0.5–2 us | ~10–30 min |
| Thread context switch (cold cache) | ~1–3 us | ~30 min |
| Fast Userspace Mutex (futex) wake | ~2–5 us | ~1 hour |
| 1 MiB sequential DRAM read (1 core) | ~50–100 us | ~1–3 days |
| 4 KiB NVMe (SLC ent. / TLC main.) | ~10–30 / 40–80 us | ~4–12 hr |
| 1 MiB NVMe read (PCIe 5.0 x4) | ~100–300 us | ~1–4 days |
| In-rack RTT (RDMA / kernel TCP) | ~2–10 / 25–100 us | ~2 hr / 1 day |
| Rotating disk seek (archival) | ~5–10 ms | ~2–4 months |
| London ↔ New York fiber RTT | ~70 ms | ~2.2 years |

**What broke since Jeff Dean's 2012 list:** Datacenter Round-Trip Time (RTT) fell from 500 us to ~25–100 us over kernel TCP (the *software stack*, not the wire, dominates). Enterprise Single-Level Cell (SLC) NVMe fell to ~10–30 us vs. ~40–80 us on Triple/Quad-Level Cell (TLC/QLC) drives. Even with CXL 4.0 doubling link speed to 128 GT/s, the controller hop still adds ~200 ns. Most crucially, **Remote Direct Memory Access (RDMA) (~2–10 us) now beats local NVMe**, making disaggregated storage viable, while the **~100× L1-to-DRAM cliff** makes data layout king.

### 3.5 Worked Micro-Example & The Four Laws

Trace a warm JVM HTTP endpoint: parse JSON, `GET` one key from in-rack Redis (60 us TCP RTT), serialize JSON, reply (mitigated `c = 250 ns`):

| Stage | Syscalls | CPU Time | Wall Time |
| :--- | :--- | :--- | :--- |
| `epoll_wait` ready fd | 1 | 0.25 us | 0.25 us |
| `read()` request + copy | 1 | 0.75 us | 0.75 us |
| Parse JSON + build key | 0 | 8.00 us | 8.00 us |
| `write()` Redis + TCP stack | 1 | 2.25 us | 2.25 us |
| Wait for Redis (parked) | 0 | 0 | 60.00 us |
| `epoll_wait` + `read()` reply | 2 | 1.00 us | 1.00 us |
| Futex wake + scheduler run | 0 | 2.00 us | 3.00 us |
| Serialize JSON response | 0 | 10.00 us | 10.00 us |
| `write()` HTTP reply | 1 | 2.25 us | 2.25 us |
| **Total (happy path p50)** | **6** | **~26 us** | **~88 us** |

One core can retire `1s ÷ 26 us ≈ 38,000 req/s`, while each request waits 62 us doing nothing (why async/event-loop servers exist). Now look at where **p99** comes from: involuntary preemption (+0.1–10 ms), major page fault (+50–500 us), remote NUMA (+2× every access), deep C-state wake (+50–150 us), GC safepoint (+0.5–20 ms), or **one dropped packet triggering Linux's 200 ms minimum TCP Retransmission Timeout (RTO)** — a **2,300× tail** no JVM flag can fix ([Chapter 12](../03-storage-and-networking/12-sockets-epoll-tcp-tuning-and-c10m.md)).

**Rank three fixes before writing code:**
- Batch 6 syscalls → 1 via `io_uring`: saves 1.25 us (~5%).
- Pin threads + memory to one NUMA node: drops CPU to ~22 us (~15%).
- Replace JSON with binary framing: cuts 18 us parse/serialize → ~10 us total (~60%!).

**Median latency is your code; tail latency is the operating system.** Four laws fall directly out of the cost ladder:

1. **Law 1 — Locality beats everything:** `effective_ns = hit × 1 + (1 - hit) × 100`. At 99% L1 hit rate, average access is **1.99 ns**; at 90% it jumps to **10.9 ns** (5.5× slower). `int[]` streams through the prefetcher; `ArrayList<Integer>` chases scattered heap pointers ([Chapter 02](02-cpu-caches-coherence-and-data-layout.md)).
2. **Law 2 — Fixed boundary cost → batch:** 250 ns per syscall hurts 1-byte writes and vanishes on 64 KiB batches.
3. **Law 3 — Sharing writable state across cores is the costliest move:** Transferring a dirty 64-byte cache line costs ~40–80 ns and serializes cores. Do not share; shard or pad.
4. **Law 4 — Blocking trades latency for CPU:** Futex wake (~2–5 us) vs. spinning (0 us, 100% core).

```text
+------------- THE FOUR LAWS DECISION TREE --------------+
| Slow, single-threaded, CPU-bound?                      |
|   -> LAW 1: fix data layout              [Ch 02-04]    |
| Slow, many tiny I/O operations?                        |
|   -> LAW 2: batch / amortise             [Ch 10, 13]   |
| Slower as you add threads?                             |
|   -> LAW 3: stop sharing cache lines     [Ch 02, 09]   |
| Fast median, ugly p99 spikes?                          |
|   -> LAW 4: audit blocking & OS jitter   [Ch 07, 18]   |
+--------------------------------------------------------+
```

---

## 4. In Production & Live Inspection

Every edge of the mental model is load-bearing in modern production fleets:

- **eBPF & XDP:** Meta's Katran L4 load balancer, Cilium (Google Kubernetes Engine Dataplane V2), Cloudflare DDoS mitigation, and Netflix observability run verified native bytecode inside the kernel. Standardized as **RFC 9669**, eBPF also ships on Windows ([Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)).
- **Pluggable schedulers (`sched_ext`):** With `CONFIG_SCHED_CLASS_EXT`, teams hot-swap workload-specific BPF CPU schedulers with a kernel watchdog that evicts buggy policies ([Chapter 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)).
- **`io_uring`:** Shared submission/completion rings power ScyllaDB, PostgreSQL async I/O, and Rust's Tokio — though security policy matters: after `io_uring` drove a disproportionate share of kernel bug-bounty exploits, Google disabled it on Android/ChromeOS/fleet servers and Docker dropped it from its default `seccomp` profile ([Chapter 13](../03-storage-and-networking/13-io-uring-and-modern-async-io.md)).
- **Kernel bypass, lock-free & time:** DPDK achieves 14.88M pps line rate on 10GbE via poll-mode drivers; Address Family eXpress Data Path (`AF_XDP`) offers selective zero-copy queues; Read-Copy-Update (RCU) and LMAX Disruptor enforce Law 3; Precision Time Protocol (PTP, IEEE 1588) NIC timestamps prove sub-microsecond event order ([Chapters 15, 18, 19](../05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md)).
- **Mainstream backend stacks:** Kafka batches via `linger.ms` (Law 2); Redis and Nginx pin single-threaded event loops to avoid cross-core cache bounce (Law 3); **JDK 27** enables Compact Object Headers by default (JEP 534), packing more objects per cache line (Law 1).

Inspect your own machine's floor in 30 seconds:

```bash
# 1. Kernel version & active CPU security mitigations
uname -r
grep . /sys/devices/system/cpu/vulnerabilities/*

# 2. Core layout, caches & NUMA node distances
lscpu -e
numactl --hardware

# 3. Context switches & cache misses for a live PID
pidstat -w -p <PID> 1 5
perf stat -p <PID> -- sleep 5

# 4. Check IRQ rate & seccomp syscall filter status
mpstat -I SUM 1 3
grep Seccomp /proc/<PID>/status
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Before rewriting architecture around a microsecond benchmark, weigh the real alternatives:

| Alternative | Real Win | Real Cost | Verdict |
| :--- | :--- | :--- | :--- |
| Unikernel | No ring crossings | No `perf`, eBPF, ops | Niche appliances |
| Microkernel (seL4) | Verified isolation | Priced IPC per hop | Safety-critical |
| Scale out | Capacity, simple | +25–100 us/hop, fan-out | Default, not tail fix |
| Full bypass (DPDK) | Sub-us packets | Dedicated cores, no tools | Datapath only |
| Rewrite in C++ | Drops GC & boxing | Leaves Laws 1–4 unfixed | Necessary ≠ enough |

*(Microkernels trade free in-kernel function calls for priced Inter-Process Communication (IPC) round trips; Linux got extensibility via eBPF without that IPC tax.)*

**Critical gotchas to avoid:**
- **Never bypass before profiling:** Cutting 6 syscalls via `io_uring` saved 5% in Section 3.5; killing JSON saved 60%. Always rank costs with the ladder first.
- **Scale-out can worsen p99:** Adding a network hop trades a 100 ns memory problem for a 50 us TCP RTT and multiplies the hosts that can suffer an outlier tail.
- **Prefer `AF_XDP` over full DPDK when possible:** Full DPDK forfeits sockets, `tcpdump`, and iptables while burning cores at 100%. `AF_XDP` captures ~80% of the zero-copy win while keeping Linux networking for control traffic.
- **Language ≠ mechanical sympathy:** A NUMA-pinned, batched, false-sharing-free JVM service routinely beats a naive C++ service with pointer-chasing layouts and contended counters.

---

## 6. 60-Second Cheat Sheet

- **Kernel reality:** The kernel is Ring 0 code your own thread jumps into on the same core — not a separate process or daemon.
- **Core identity:** `latency = work + interference`. Median latency is your code; p99.9 tail latency is scheduling, faults, NUMA, C-states, and TCP retransmits.
- **Syscall floor:** Budget **~250 ns** per mitigated syscall (~3× the unmitigated ~85 ns cost due to KPTI/IBRS/MDS/`seccomp`). Use vDSO, batching, `io_uring`, or eBPF to amortize or avoid it.
- **Mode vs. context switch:** Mode switch = same thread, warm caches (~250 ns). Context switch = new thread, cold caches (~1–3 us).
- **The 100× wall:** L1 hit (~1 ns) vs. local DRAM (~100 ns) makes data layout (Law 1) more decisive than big-O constants.
- **Interrupts vs. polling:** Interrupts collapse into livelock under flood; Linux NAPI dynamically switches from IRQ to polling per burst.
- **Modern inversion:** In-rack RDMA (~2–10 us) is now faster than a local NVMe SSD (~10–80 us).
- **Compression test:** Redraw the Section 2 stack from memory and label five edges with their nanosecond/microsecond prices — every chapter ahead zooms into one of those edges.

---

**Index:** [OS Fundamentals](../README.md) | **Next:** [02. CPU Caches, Coherence & Data Layout](02-cpu-caches-coherence-and-data-layout.md)
