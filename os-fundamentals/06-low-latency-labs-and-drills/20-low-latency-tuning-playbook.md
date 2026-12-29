[← OS Fundamentals Index](../README.md) · Chapter 20 of 21 · Track: Low-Latency, Labs & Drills

# 20. The Low-Latency Tuning Playbook

> **Your median latency is a property of your code; your p99.9 is a property of your machine's configuration.** Tuning does not make instructions faster—it deletes discretionary OS, firmware, and hardware interruptions from the cores running your hot path. Treat this chapter as an ordered operational runbook: measure first, apply one layer at a time, and gate every knob in Continuous Integration (CI).

---

## 1. The Engineering Problem

Every request's wall-clock latency obeys `latency = work + interference`. Your CPU profiler only sees `work`; the 40× spike at p99.9 lives in `interference` (C-state wakeups, timer ticks, interrupts, compaction stalls, remote memory hops). Two tiny equations explain why tuning fixes tails while barely touching averages:

- **Tails compound across stages:** If a request crosses `m` stages and each stalls with probability `q`, clean execution is `P_clean = (1 - q)^m`. With `q = 0.001` and `m = 10`, `P_clean = 0.990`—a per-stage p99.9 becomes a whole-request **p99**.
- **The 1000 Hz tick illusion:** A timer tick firing `f = 1000/s` for `c = 3 µs` burns only `0.3%` CPU (`duty = f × c`). Against a `d = 5 µs` hot path, however, `P_hit ≈ f × (d + c) = 1000 × 8 µs = 0.8%`—owning everything above **p99.2**. Dropping the tick to ~1 Hz via `nohz_full` pushes `P_hit` to `0.0008%` (below p99.999).

### Rule Zero: Measure the Tail Before Touching a Knob

Never tune blind, and never trust a 30-second low-rate soak. Putting `k = 100` observations above percentile `p` requires `n ≥ k / (1 - p)` samples—at least **100,000 samples** for a real p99.9. Capture a full baseline (p50/p99/p99.9/p99.99/max) with four instruments first:

| Instrument | What It Exposes | Layer |
| :--- | :--- | :--- |
| `rtla osnoise` / `hwlatdetect` | Firmware System Management Interrupts (SMIs) | Below OS |
| `cyclictest -p 80 -m -h 400` | Timer wakeup jitter (track **Max**) | Kernel/sched |
| `perf` / `ftrace` / eBPF | What ran instead of your thread | Kernel + app |
| HdrHistogram (app-side) | True end-to-end request tail | Application |

---

## 2. The Mental Model in One Picture

Apply changes **bottom-up**—no Linux sysctl can rescue a Basic Input/Output System (BIOS) stealing cores via firmware interrupts, and boot flags require a reboot anyway:

```text
  LATENCY TUNING STACK (apply bottom-up, verify per step)
  ┌─────────────────────────────────────────────────────┐
  │ L6  Application Contract                            │
  │     Pin threads, zero-alloc hot path, pre-sized     │
  │     rings, lock-free queues, JVM safepoint control  │
  ├─────────────────────────────────────────────────────┤
  │ L5  Network Path                                    │
  │     Fence irqbalance, pin MSI-X, align RSS/XPS,     │
  │     TCP_NODELAY, busy-poll + irq_suspend (or DPDK)  │
  ├─────────────────────────────────────────────────────┤
  │ L4  Memory & NUMA                                   │
  │     Local node (CPU+RAM+NIC), 2M/1G HugeTLB,        │
  │     THP=madvise/defer, mlockall, pre-touch, no swap │
  ├─────────────────────────────────────────────────────┤
  │ L3  cgroup v2 Isolation                             │
  │     Confine noise to housekeeping; hot workload in  │
  │     cpuset.cpus.partition=isolated (never cpu.max)  │
  ├─────────────────────────────────────────────────────┤
  │ L2  Runtime Kernel Sysctls & Power                  │
  │     performance+EPP, /dev/cpu_dma_latency, vm.*,    │
  │     workqueue cpumask, offline/online stale timers  │
  ├─────────────────────────────────────────────────────┤
  │ L1  Boot Line & TuneD                               │
  │     nohz_full, rcu_nocbs, irqaffinity, hugepages,   │
  │     iommu=pt, clocksource=tsc (via TuneD profiles)  │
  ├─────────────────────────────────────────────────────┤
  │ L0  Firmware / BIOS                                 │
  │     Cap C-states (C1/C1E), lock P-states, SMT off   │
  │     on hot cores, NUMA NPS/SNC, kill SMI sources    │
  └─────────────────────────────────────────────────────┘
```

---

## 3. How It Actually Works

Every layer below assumes you have inspected hardware topology first (`lscpu -e`, `lstopo`, and `thread_siblings_list`) so you never accidentally isolate Simultaneous Multi-Threading (SMT) siblings or split a thread from its Network Interface Card (NIC).

### 3.1 Layers 0–1: Firmware, Boot Line & TuneD

**Layer 0 (Firmware / BIOS)** eliminates hardware-invisible stalls:

- **Cap idle states (`C1`/`C1E`):** Worst-case wakeup stall is bounded by `max(exit_latency)` of enabled states in `/sys/devices/system/cpu/cpuN/cpuidle/state*/latency`. Disable `C6` and deeper states on hot cores.
- **Lock clocks & power profile:** Select "Max Performance", disable dynamic P-state downclocking, and decide on Turbo explicitly (keep on for peak single-thread speed, or disable via `no_turbo=1` to stop clock oscillation under all-core load).
- **Disable SMT / Hyper-Threading** on latency-critical cores (or leave sibling CPUs strictly empty) so a neighbor thread never steals execution units or L1/L2 cache.
- **Preserve locality & kill SMIs:** Set Non-Uniform Memory Access (NUMA) Nodes Per Socket (NPS) / Sub-NUMA Clustering (SNC) for locality rather than cross-socket interleaving. Disable USB legacy emulation and aggressive memory patrol scrubbing to suppress SMIs—verify zero gaps with `rtla osnoise` or `hwlatdetect`.

**Layer 1 (Boot Line & `TuneD`)** partitions each NUMA socket into **housekeeping** cores (OS daemons, interrupts, timers) and **isolated** cores (one pinned hot thread per core):

```text
  2-SOCKET, 16-CORE TOPOLOGY (SMT off, 8 cores/socket)
  ┌─────────────────────────┐  ┌─────────────────────────┐
  │ NODE 0 (+ NIC PCIe)     │  │ NODE 1                  │
  │ 0-1   │ 2 3 4 5 6 7     │  │ 8-9   │ 10 11 12 13..15 │
  │ house │ ISOLATED        │  │ house │ ISOLATED        │
  └─────────────────────────┘  └─────────────────────────┘
    Rule: pin hot threads on the NIC's own NUMA node.

  # Preferred: TuneD cpu-partitioning / realtime profile
  # (/etc/tuned/cpu-partitioning-variables.conf)
  isolated_cores=2-7,10-15

  # Key boot flags (audit via /proc/cmdline):
  nohz_full=2-7,10-15          # ~1 Hz tick (1 task/CPU)
  rcu_nocbs=2-7,10-15          # offload RCU callbacks
  irqaffinity=0-1,8-9          # default IRQ home
  default_hugepagesz=1G hugepagesz=1G hugepages=32
  intel_iommu=on iommu=pt      # passthrough DMA overhead
  processor.max_cstate=0       # or C1; avoid idle=poll
  clocksource=tsc tsc=reliable # fast vDSO clock (Ch 18)
  nosoftlockup skew_tick=1     # stop lockup/tick storms
```

- **Modern late-2026 defaults:** Avoid monolithic `isolcpus=`—prefer dynamic cgroup v2 `cpuset.cpus.partition=isolated` (or scoped `isolcpus=domain,managed_irq,...` only when boot-time managed-IRQ exclusion is required). Modern Linux kernels (6.12/6.18/7.3 LTS and 7.4 mainline) automatically couple `nohz_full=` with Read-Copy-Update (RCU) callback offloading (`rcu_nocbs`), and enterprise fleets manage boot + sysfs isolation via **`TuneD`** (`cpu-partitioning` / `realtime`) instead of hand-edited GRUB strings.
- **Watch the `nohz_full` catch:** A CPU only stays tickless while running **at most one runnable task**. Put two busy threads on the same core and the periodic tick returns immediately. See [Ch 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md) and [Ch 18](../05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md).

### 3.2 Layers 2–3: Runtime Sysctls & cgroup v2 Isolation

**Layer 2 (Runtime Kernel Knobs)** are instant to test and revert:

- **Frequency & HWP hints:** Set `scaling_governor=performance` *and* `energy_performance_preference=performance` under Hardware-managed P-states (HWP) (`intel_pstate` / `amd-pstate`).
- **Per-process idle cap (beats `idle=poll`):** Open `/dev/cpu_dma_latency`, write a 32-bit `0` (µs), and hold the file descriptor open. The kernel forbids deep C-states while the process lives and releases the cap automatically on exit—avoiding `idle=poll`'s permanent power/thermal tax:

```c
int fd = open("/dev/cpu_dma_latency", O_RDWR);
int32_t target_us = 0;  /* cap wakeup latency to 0 us */
write(fd, &target_us, sizeof(target_us)); /* keep open */
```
- **Core sysctls & background kthreads:** Set `vm.swappiness=0`, bound dirty writeback with `vm.dirty_bytes` / `vm.dirty_background_bytes`, set `vm.zone_reclaim_mode=0`, `kernel.numa_balancing=0`, raise `vm.stat_interval`, keep `kernel.sched_rt_runtime_us=950000` (safety hatch), and set `net.core.busy_poll` / `busy_read` when polling. Restrict `/sys/devices/virtual/workqueue/cpumask` and `writeback/cpumask` to housekeeping CPUs, then offline/online each isolated CPU once post-boot to evict stale timers.

**Layer 3 (cgroup v2)** flips the classic mindset: **confine the noise** rather than boxing your app. Pin `systemd` (`CPUAffinity=0-1,8-9` in `/etc/systemd/system.conf`), `system.slice`, `user.slice`, and logging/monitoring agents to housekeeping cores, and give the hot service an exclusive `cpuset.cpus.partition=isolated` cgroup (disables load balancing at runtime, no reboot):

```text
  / (cgroup v2 root)
  ├── system.slice   cpuset.cpus = 0-1,8-9   (all daemons)
  ├── user.slice     cpuset.cpus = 0-1,8-9   (SSH, agents)
  ├── init.scope     cpuset.cpus = 0-1,8-9   (systemd)
  └── hotpath.slice  cpuset.cpus = 2-7,10-15
                     cpuset.cpus.partition = isolated

  # /etc/systemd/system/hotpath.service (key directives)
  AllowedCPUs=2-7,10-15        AllowedMemoryNodes=0-1
  CPUSchedulingPolicy=fifo     CPUSchedulingPriority=80
  LimitMEMLOCK=infinity        MemoryLock=yes
```

> **Critical trap:** Never cap a latency-critical container or Kubernetes pod with `cpu.max` (CPU limits). Exceeding quota freezes threads until the next 100 ms period—check `nr_throttled` in `cpu.stat`. Use dedicated `cpuset.cpus` (`Guaranteed` QoS with static CPU Manager). See [Ch 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md).

### 3.3 Layers 4–5: Memory, NUMA & the Network Path

**Layer 4 (Memory & NUMA)** eliminates Translation Lookaside Buffer (TLB) walks, page faults, and cross-socket hops ([Ch 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md), [Ch 04](../01-hardware-and-memory/04-allocators-fragmentation-and-numa.md)):

- **Same-node rule:** Thread, memory, and NIC must share one NUMA node (`numactl --cpunodebind=0 --membind=0`, verified via `numastat -p`). On a typical 2.1× remote-distance box, even 10% remote reads inflate effective memory latency by 11% and bloat tail variance. Use parallel first-touch when initializing multi-node arenas.
- **Hugepages without compaction stalls:** Reserve explicit 2 MiB or 1 GiB HugeTLB pages at boot for hot heaps. Set Transparent Hugepages (THP) to `enabled=madvise` and `defrag=defer` (never `defrag=always`, which triggers synchronous compaction stalls—watch `compact_stall` in `/proc/vmstat`). Multi-size THP (mTHP, 16–64 KiB) offers lower-spike middle ground for general workloads.
- **Zero hot-path faults:** Disable swap, call `mlockall(MCL_CURRENT | MCL_FUTURE)` (with `LimitMEMLOCK=infinity`), and pre-touch all buffers at startup. On the JVM: `-Xms=Xmx`, `-XX:+AlwaysPreTouch`, `-XX:+UseNUMA`, `-XX:+UseLargePages`.

**Layer 5 (Network Path)** removes interrupt jitter and batching delays ([Ch 11](../03-storage-and-networking/11-network-rx-tx-path-napi-and-steering.md), [Ch 12](../03-storage-and-networking/12-sockets-epoll-tcp-tuning-and-c10m.md)):

- **IRQ & queue hygiene:** Fence `irqbalance` via `IRQBALANCE_BANNED_CPULIST` (or stop it on single-purpose boxes), pin NIC Message Signaled Interrupts (MSI-X) to the NIC's local NUMA node, size queues cleanly (`ethtool -L eth0 combined N` to tame managed IRQs), disable RX coalescing (`ethtool -C eth0 rx-usecs 0`), and align Receive Side Scaling (RSS) + Transmit Packet Steering (XPS) 1:1 with worker cores.
- **Queueing & sockets:** Use `fq` or `fq_codel` queueing disciplines, set `TCP_NODELAY=1` (eliminates the 40 ms Nagle + delayed-ACK stall) and `TCP_QUICKACK=1` where needed.
- **Modern NAPI polling:** Enable per-New API (NAPI) `irq_suspend_timeout` with `SO_PREFER_BUSY_POLL` (`EPIOCSPARAMS`) to get busy-poll latency under load and normal IRQs when idle—group sockets by `SO_INCOMING_NAPI_ID` (one epoll set per NAPI ID)—or pin Threaded NAPI kthreads (`napi/<if>-<id>`). Once your budget drops under single-digit microseconds, stop tuning the kernel and jump to kernel bypass ([Ch 15](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md), [Ch 19](19-hft-networking-wire-to-trade.md)).

### 3.4 Layer 6: The Application Contract

An isolated core is wasted if user code stalls itself:

- **Scheduling & pinning:** Pin one hot thread per isolated core (`taskset` / `sched_setaffinity`). Use `SCHED_FIFO` at priority ~80—never 99 (which outranks kernel watchdogs and wedges the CPU on spin bugs). Non-isolated cores use Linux's Earliest Eligible Virtual Deadline First (EEVDF) fair scheduler (or custom BPF policies via `sched_ext`).
- **Zero-alloc, lock-free hot path:** Pre-allocate object pools and ring buffers (LMAX Disruptor, Aeron, ScyllaDB style), pad contended counters to 64-byte cache lines to kill false sharing ([Ch 02](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)), avoid blocking locks/syscalls ([Ch 09](../02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md)), and warm branch predictors/JIT with synthetic traffic before taking live load.
- **JVM contract:** Pair Generational ZGC or Shenandoah with `-Xlog:safepoint`—measure *time-to-safepoint*, where one thread in a long counted loop stalls every other thread. Remember virtual threads do not escape OS physics; a parked carrier still obeys the scheduler you tuned.

---

## 4. In Production & Live Inspection

Applying the layers one step at a time on a 2-socket, 16-core server (SMT off, 25 GbE on node 0, ~6 µs request work) shows the universal signature: **p50 barely moves (-13%) while p99.9 collapses 105×**:

| Step | Change Applied | `cyclictest` Max | App p50 / p99.9 |
| :--- | :--- | :--- | :--- |
| 0 | Stock Linux baseline | 1842 µs | 6.2 / 1904 µs |
| 1 | BIOS: USB legacy + scrub off | 431 µs | 6.2 / 448 µs |
| 2–3 | Ban C2+ on 4–7; `perf` + EPP | 298 µs | 5.9 / 301 µs |
| 4 | `nohz_full` + `rcu_nocbs` + iso | 41 µs | 5.9 / 52 µs |
| 5–6 | Pin IRQs, workqueues, offline | 14 µs | 5.9 / 21 µs |
| 7 | 1G hugepages + `mlockall` | 11 µs | 5.4 / 18 µs |

Three takeaways from this trace: **Step 1** removed 75% of the tail before a single Linux knob moved (firmware SMIs); **Step 4** matched our `P_hit` tick formula almost to the microsecond (301 → 52 µs); and **Step 7** was the only step that materially lowered p50, because hugepages cut steady-state TLB misses on every request rather than removing rare spikes.

### 5-Command Boot & CI Verification Gate

BIOS updates, kernel upgrades, and Puppet/Ansible runs silently revert tuning. Run this gate on every boot and pre-deploy, and archive an **artifact bundle** per run (full HdrHistogram dump, `/proc/cmdline`, `lscpu`, `turbostat`, `dmidecode -t bios`, `cpuidle`/`cpufreq` sysfs, `smp_affinity_list`, `numactl -H`, `cpuset.cpus.partition`, and `rtla osnoise` output) so future regressions become a 60-second `diff`:

```bash
# 1. Firmware SMI check (expect 0 gaps > budget)
rtla osnoise top -c 4-7 -d 60s

# 2. Boot flags & dynamic cgroup v2 isolated partition
grep -E 'nohz_full|rcu_nocbs' /proc/cmdline
cat /sys/fs/cgroup/hotpath.slice/cpuset.cpus.partition

# 3. Governor, C-state bans & zero cgroup throttling
cat /sys/devices/system/cpu/cpu4/cpufreq/scaling_governor
cat /sys/devices/system/cpu/cpu4/cpuidle/state2/disable
grep nr_throttled /sys/fs/cgroup/hotpath.slice/cpu.stat

# 4. No stray IRQs on hot cores + zero compaction stalls
grep -H . /proc/irq/*/smp_affinity_list | grep -E '[4-7]'
grep compact_stall /proc/vmstat

# 5. Machine floor under realistic background load
cyclictest -p 80 -t 4 -a 4-7 -i 200 -m -D 5m -h 400 -q
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Every knob sends an invoice. The right question is never *"how low can latency go?"*—it is **"what is the cheapest configuration that meets our Service Level Objective (SLO) with margin?"**

| Knob | Hidden Cost | Blast Radius / Gotcha | When to Skip |
| :--- | :--- | :--- | :--- |
| Ban C-states / `idle=poll` | Power + heat cuts Turbo | `idle=poll` pins 100% CPU | Use `/dev/cpu_dma_latency` |
| SMT off / isolated cores | Halves threads; idle waste | Poor bin-packing density | Elastic cloud microservices |
| `mlockall` + no swap | Zero swap cushion | Pressure → instant OOM | Mixed-tenant host |
| `SCHED_FIFO` + `nosoftlockup` | No hang detector | Spin bug wedges CPU | Untrusted / complex code |
| `ignore_ce` (Machine Check) | Silences ECC RAM alerts | Dying DIMM goes unseen | Unless BMC/IPMI logs ECC |
| `mitigations=off` | Spectre/MDS exposure | **Exploitable leak** | **Always** if multi-tenant |

- **`mitigations=off` policy:** Never enable on multi-tenant hosts, containers, or boxes running untrusted code/scripts. Defensible only on physically isolated, single-tenant appliances with written security sign-off.
- **`PREEMPT_RT` vs tuned mainline:** Upstream in mainline Linux since 6.12 (available across 6.12/6.18/7.3 LTS and 7.4), `PREEMPT_RT` makes spinlocks and IRQs preemptible to bound **worst-case** latency—at the price of higher average overhead and lower throughput. Pick `PREEMPT_RT` for hard deadlines (robotics, audio); pick tuned mainline + isolated cores when your hot path stays in userspace.
- **Cloud caveat:** Shared Virtual Machines (VMs) hide BIOS, SMI control, and noisy neighbors, and can live-migrate mid-flight. You keep cgroup cpusets, hugepages, NUMA (where exposed), IRQ affinity, and Layer 6—if sub-50 µs p99.9 is the product, rent bare metal.

---

## 6. 60-Second Cheat Sheet

- **Measure tail first:** Capture ≥100k samples for p99.9 and run `rtla osnoise` / `hwlatdetect` before touching Linux—firmware SMIs can hide 75% of your tail.
- **Work bottom-up, one knob at a time:** Firmware (L0) → Boot/`TuneD` (L1) → Runtime sysctls (L2) → cgroup v2 (L3) → Memory/NUMA (L4) → Network (L5) → App (L6).
- **Prefer modern isolation:** Use `TuneD` (`cpu-partitioning`) and dynamic cgroup v2 `cpuset.cpus.partition=isolated` over monolithic `isolcpus=`, and confine OS noise to housekeeping cores.
- **Kill the silent stall trio:** Ban `cpu.max` quotas (`nr_throttled`), ban THP `defrag=always` (`compact_stall`), and set `TCP_NODELAY=1` + startup pre-touch (`-XX:+AlwaysPreTouch`).
- **Keep `nohz_full` honest:** One runnable thread per isolated core, RCU callbacks offloaded (`rcu_nocbs`), and IRQs + workqueues fenced to housekeeping CPUs.
- **Gate against drift:** Untested tuning decays on the next kernel or BIOS update—assert knobs in boot/CI scripts and archive full config + histogram bundles.

---

**Previous:** [19. HFT Networking: Wire to Trade](19-hft-networking-wire-to-trade.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [21. Measurement Recipes & Interview Drills](21-measurement-recipes-and-interview-drills.md)
