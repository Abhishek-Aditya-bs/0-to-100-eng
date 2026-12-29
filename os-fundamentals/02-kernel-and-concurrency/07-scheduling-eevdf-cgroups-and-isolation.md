[← OS Fundamentals Index](../README.md) · Chapter 07 of 22 · Track: Kernel & Concurrency

# 07. CPU Scheduling: EEVDF, Cgroups & Isolation

> **Latency is `service time + wait time`. Your profiler only sees the first term; the Linux scheduler owns the second.** When a Kubernetes pod at 35% average CPU hits exact 100 ms p999 cliffs, the culprit is rarely slow application code—it is runqueue wait, cgroup quota throttling, or cache-cold core migrations.

## 1. The Engineering Problem

You run a Spring Boot microservice on a 32-vCPU Kubernetes node. Average CPU utilization sits at a comfortable 35%, yet p999 latency spikes in exact 100 ms cliffs. Flame graphs show the HTTP handler doing 2 ms of work; the other 98 ms vanishes without a trace.

That missing time is **runnable-but-not-running** wait time. Between 200 Tomcat workers, 8 Kafka consumers, Garbage Collector (GC) threads, and Just-In-Time (JIT) compiler threads, ~250 threads compete for a handful of cores. Four distinct scheduler mechanisms create tail spikes that look identical inside a Java Virtual Machine (JVM) profiler:

| Symptom | Root Cause | Mechanism |
| :--- | :--- | :--- |
| 5–20 ms steady stalls | Oversubscription | Runqueue wait |
| 50–100 ms sharp cliffs | Quota exhaustion | cgroup throttling |
| 100–300 µs jitter | Cold L3 / TLB | Core migration |
| Sub-ms core spikes | Kernel theft | Interrupts / timers |

Adding more cores rarely solves this alone. More cores create more per-CPU runqueues, which triggers more load balancing and migrations—evicting warm L1/L2/L3 caches and Translation Lookaside Buffer (TLB) entries (see [Chapter 02](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md) and [Chapter 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md)). Scheduling is a locality problem wearing a fairness costume, trapped in a three-way trade-off:

- **Throughput:** long slices, batched work, keep every core busy.
- **Fairness:** no task starves, honor relative weights.
- **Latency:** wake-to-run in microseconds for interactive work.

Long slices win throughput and hurt latency; short slices win latency and burn cycles in context switches. Modern Linux (**6.12 / 6.18 / 7.3 LTS** and **7.4 mainline**) tackles this with **Earliest Eligible Virtual Deadline First (EEVDF)** as the default general-purpose scheduler and pluggable **`sched_ext`** programs when a fleet needs custom policy.

## 2. The Mental Model in One Picture

Every CPU maintains its own runqueue (`struct rq`) and checks scheduling classes in strict priority order—there is no fair sharing across classes. Normal workloads run under EEVDF (or a loaded `sched_ext` policy), where EEVDF splits scheduling into two clean questions: *entitlement* first, *urgency* second.

```text
  STRICT SCHEDULER CLASS PRIORITY (per-CPU struct rq)
  ─────────────────────────────────────────────────────
  1. STOP     CPU hotplug, forced migration (internal)
  2. DL       SCHED_DEADLINE (bandwidth contract)
  3. RT       SCHED_FIFO, SCHED_RR (priorities 1..99)
  4. FAIR/EXT EEVDF (NORMAL/BATCH) or sched_ext (eBPF)
  5. IDLE     SCHED_IDLE (runs only when core is empty)

  INSIDE EEVDF: TWO-STAGE PICK ON EACH RUNQUEUE
  ─────────────────────────────────────────────────────
  Runnable tasks {A, B, C, D}
       │
       ▼
  ┌───────────────────────────────────────────────────┐
  │ STAGE 1 — ELIGIBLE?  (lag = w_i × (V - v_i) ≥ 0)  │
  │ Drop tasks already ahead of weighted avg time V.  │
  └─────────────────────────┬─────────────────────────┘
                            │ eligible subset: {A, B, C}
                            ▼
  ┌───────────────────────────────────────────────────┐
  │ STAGE 2 — EARLIEST VIRTUAL DEADLINE?              │
  │ Pick smallest vd_i = ve_i + (slice_i × 1024/w_i)  │
  └─────────────────────────┬─────────────────────────┘
                            ▼
  Run winner -> vruntime rises -> lag < 0 -> skipped
```

The Kafka analogy is exact: **eligibility** is consumer lag, **virtual deadline** is `max.poll.interval`, and **request slice** is `max.poll.records`. Halving `max.poll.records` makes a consumer respond sooner without giving it a larger share of the topic's partitions.

## 3. How It Actually Works

### 3.1 Fair Share & EEVDF from First Principles

Imagine an ideal CPU running all `N` tasks simultaneously at `1/N` speed. Real cores run one thread at a time, so Linux simulates that ideal clock with per-task **virtual runtime (`vruntime`)**:

```text
  Δvruntime = Δreal × (1024 / w_i)   [calc_delta_fair]
  share_i   = w_i / Σ w_j            [long-run share]
```

Every real nanosecond costs a task `1024 / w_i` virtual nanoseconds, where `1024` is `NICE_0_LOAD`. Nice values (`−20` to `+19`) form a geometric ~1.25× ladder in `sched_prio_to_weight[40]`:

| `nice` | Weight `w` | vs `nice 0` | Typical Workload |
| :--- | :--- | :--- | :--- |
| −20 | 88761 | 86.7× | Audio / RT-adjacent |
| −5 | 3121 | 3.05× | Latency-critical API |
| 0 | 1024 | 1.00× | Default service |
| +5 | 335 | 0.33× | Background compaction |
| +19 | 15 | 0.015× | `nice -n 19 make` |

**Why CFS had to go.** The Completely Fair Scheduler (CFS, Linux 2.6.23 through 6.5) always picked the smallest `vruntime`. Latency and share were welded together: lowering wake-to-run delay meant lowering `nice`, which permanently stole CPU share. Worse, CFS fast-forwarded waking sleepers toward the runqueue minimum, letting CPU hogs erase debt by sleeping 1 µs.

**EEVDF (default since Linux 6.6)** tracks the runqueue's weighted-average virtual time `V` and each task's **lag**:

```text
  V     = Σ((v_i - v0) × w_i) / Σ(w_i) + v0
  lag_i = w_i × (V - v_i)     [eligible iff lag_i ≥ 0]
  vd_i  = ve_i + (r_i × 1024 / w_i)
```

Here `v0` is a moving origin (`zero_vruntime`) preventing 64-bit overflow, `ve_i` is the task's virtual eligible time (`vruntime`), and `r_i` is its requested slice in nanoseconds. To avoid division drift, `entity_eligible()` cross-multiplies in 128-bit integer math. Because the red-black tree is keyed by `vruntime`, all eligible tasks (`v_i ≤ V`) form a contiguous left prefix; augmenting each node with its subtree's minimum `vd` finds the earliest eligible deadline in `O(log n)`:

```text
  Augmented RB-tree (keyed by v, augmented by min vd)
  ────────────────────────────────────────────────────
                (v=2.1, vd=2.8)
               ╱               ╲
      (v=1.4, vd=2.1)     (v=4.3, vd=6.4)
      ╱             ╲                   ╲
  (v=0.7,vd=1.4) (v=1.9,vd=2.6)     (v=5.0,vd=7.1)

  V = 2.0 -> eligible prefix = {0.7, 1.4, 1.9}
          -> pick min vd in prefix -> v=0.7 (vd=1.4)
```

**Worked micro-example (single CPU, base slice `r = 0.70 ms`).** Threads `A` (nice 0, `w=1024`), `B` (nice 0, `w=1024`), and `C` (nice +5, `w=335`) start at `v=0`. Total weight `W = 2383`, so target shares are **42.97% / 42.97% / 14.06%**. Virtual slice advances are `0.700 ms` for `A`/`B` and `0.70 × 1024/335 = 2.140 ms` for `C`:

| Step | `A.v / B.v / C.v` | `V` | Eligible Next |
| :--- | :--- | :--- | :--- |
| 0 (—) | `0.00 / 0.00 / 0.00` | 0.000 | A, B, C |
| 1 (A) | `0.70 / 0.00 / 0.00` | 0.301 | B, C |
| 2 (B) | `0.70 / 0.70 / 0.00` | 0.602 | C |
| 3 (C) | `0.70 / 0.70 / 2.14` | 0.902 | A, B |
| 4 (A) | `1.40 / 0.70 / 2.14` | 1.203 | B |
| 5 (B) | `1.40 / 1.40 / 2.14` | 1.504 | A, B |
| 6 (A) | `2.10 / 1.40 / 2.14` | 1.805 | B |
| 7 (B) | `2.10 / 2.10 / 2.14` | 2.106 | A, B |
| 8 (A) | `2.80 / 2.10 / 2.14` | 2.406 | B, C |
| 9 (B) | `2.80 / 2.80 / 2.14` | 2.707 | C |
| 10 (C) | `2.80 / 2.80 / 4.28` | 3.008 | A, B |

Watch two steps. At Step 2 → 3, `A` and `B` sit at `0.70 > V (0.602)`, so their lag is negative and they are skipped; `C` runs despite having the latest deadline (`2.14`). **Eligibility always beats deadline.** At Step 7 → 8, `C` misses eligibility by `0.034` virtual ms (`2.140 > 2.106`); one slice later `C` is eligible again, yet `B`'s deadline (`2.80`) beats `C`'s (`4.28`), so `B` goes first. From Step 4 onward the schedule locks into a **3:3:1** cycle (`C` gets `1/7 = 14.3%` vs its `14.06%` target):

```text
  0           2.1                         7.0 ms (0.7/box)
  ├─A─┼─B─┼─C─┼─A─┼─B─┼─A─┼─B─┼─A─┼─B─┼─C─┤
  └ transient ┘└──── steady state 3:3:1 ──┘
```

Now give interactive thread `A` a short request slice (`r = 0.20 ms`) via `sched_setattr()`, while batch threads keep the default `4.2 ms` (on a 32-CPU host, `base_slice_ns = 0.70 ms × (1 + ilog2(32)) = 4.2 ms`):

```c
struct sched_attr attr = {
    .size          = sizeof(attr),
    .sched_policy  = SCHED_NORMAL,
    .sched_nice    = 0,
    .sched_runtime = 200000, /* 0.2 ms request slice */
};
syscall(SYS_sched_setattr, 0 /* self */, &attr, 0);
```

The kernel clamps `sched_runtime` to **`[100 µs, 100 ms]`** (replacing the unmerged `latency_nice` proposal). `A`'s virtual deadline sits **21× closer** than the batch tasks, so `A` wins wake-up ties immediately—yet its `vruntime` still advances per real nanosecond consumed, keeping its long-run CPU share unchanged.

**EEVDF features & preemption models:**
- **`/sys/kernel/debug/sched/features`:** `PLACE_LAG` preserves lag across sleep; `DELAY_DEQUEUE` keeps negative-lag sleepers queued so debt decays in virtual time; `RUN_TO_PARITY` shields a running task until lag hits zero; `PREEMPT_SHORT` lets genuinely shorter-slice wakers still preempt.
- **Fair policies:** `SCHED_BATCH` suppresses wakeup preemption for throughput compute; `SCHED_IDLE` gives weight 3 (341× handicap vs nice 0).
- **Kernel preemption (`preempt=` boot flag):**

| Model | Kernel Preemptible? | Typical Use |
| :--- | :--- | :--- |
| `PREEMPT_NONE` | No | Batch throughput |
| `PREEMPT_VOLUNTARY` | Explicit points | Legacy servers |
| `PREEMPT` | Yes, eagerly | Low-latency desktop |
| `PREEMPT_LAZY` | Reluctant for fair | Modern default |
| `PREEMPT_RT` | Full + threaded IRQ | Hard real-time (6.12+) |

(`PREEMPT_RT` converts spinlocks into preemptible Priority Inheritance (PI) mutexes and runs Interrupt Request (IRQ) handlers as schedulable threads.)

### 3.2 Per-CPU Runqueues, Sched Domains & Load Balancing

A single global runqueue lock would collapse into cache-line ping-pong past a few cores (see [Chapter 08](08-memory-models-barriers-and-futexes.md)). Per-CPU runqueues scale, but drift apart—so Linux builds a **scheduling domain** tree matching silicon topology:

```text
  ┌───────────────────────────────────────────────────┐
  │ NUMA / NODE  (SD_NUMA: remote DRAM + cold L3)     │
  │  ┌─────────────────────────────────────────────┐  │
  │  │ PKG / MC  (SD_SHARE_LLC: shared L3 cache)   │  │
  │  │  ┌───────────────────────────────────────┐  │  │
  │  │  │ CLS  (shared L2 / AMD CCD boundary)   │  │  │
  │  │  │  ┌─────────────────────────────────┐  │  │  │
  │  │  │  │ SMT  (2 hw threads, 1 core/L1)  │  │  │  │
  │  │  │  └─────────────────────────────────┘  │  │  │
  │  │  └───────────────────────────────────────┘  │  │
  │  └─────────────────────────────────────────────┘  │
  └───────────────────────────────────────────────────┘
```

Here **SMT** is Simultaneous Multi-Threading (Hyper-Threading), **LLC** is Last-Level Cache (L3), **CCD** is an AMD EPYC Core Complex Die (each CCD owns a separate L3 slice), and **NUMA** is Non-Uniform Memory Access (see [Chapter 04](../01-hardware-and-memory/04-allocators-fragmentation-and-numa.md)).

Three mechanisms place and rebalance tasks:
1. **Wake-up placement (`select_task_rq_fair()`):** runs before any load balancer:

```text
  1. Previous CPU idle?         -> reuse (warmest L1/L2)
  2. SMT / LLC sibling idle?    -> select_idle_sibling()
  3. SD_WAKE_AFFINE beneficial? -> wake near the waker
  4. Otherwise                  -> least loaded in domain
```

*Producer-consumer trap:* `wake_affine` assumes waker and wakee share data—true for a mutex handoff, false when network softirqs on CPU 0 wake Kafka workers, piling workers onto CPU 0's LLC while other cores sit idle. Waking a thread across AMD CCDs drops it into a cold L3 slice, turning ~15 ns hits into a ~100–300 µs cache-refill storm.

2. **Periodic tick balancing:** pulls work from busy groups while respecting **`migration_cost_ns` (500 µs default)**—tasks that ran less than 500 µs ago are treated as cache-hot and left in place.
3. **Idle balancing (`SD_BALANCE_NEWIDLE`):** whenever a core runs dry, it aggressively steals work up the tree. Great for throughput; brutal for p99 jitter when it yanks a warm thread across an L3 or NUMA boundary.

| Operation | Typical Cost | Why |
| :--- | :--- | :--- |
| Same-process switch | ~1–2 µs | Registers + scheduler |
| Cross-process switch | ~2–5 µs | Plus TLB / PCID churn |
| Intra-LLC migration | Tens of µs | L1/L2 cold, L3 warm |
| Cross-CCD / NUMA move | 100s µs–ms | L3 refill + remote RAM |

### 3.3 cgroup v2 CPU Weights, Quotas & the Throttling Trap

Control Groups v2 (cgroup v2) make EEVDF recursive: each container becomes a single scheduling entity competing in its parent's tree, then subdividing what it wins among its internal threads:

```text
  root cfs_rq
  ├── system.slice        cpu.weight = 100
  ├── kubepods.slice      cpu.weight = 800  (80% share)
  │     ├── pod-a         cpu.weight = 200  (53.3% box)
  │     │     └── 200 Tomcat threads (~0.27% each)
  │     └── pod-b         cpu.weight = 100  (26.7% box)
  │           └── 8 Kafka consumer threads
  └── user.slice          cpu.weight = 100
```

- **`cpu.weight`** (`1–10000`, default `100`, Kubernetes `requests`): **soft**. Only applies under contention; an idle host lets the pod burst freely. Setting `cpu.idle = 1` makes an entire cgroup behave like `SCHED_IDLE` (ideal for background compaction/reindexing).
- **`cpu.max`** (`QUOTA PERIOD` in µs, Kubernetes `limits`): **hard**. `"200000 100000"` allows 200 ms of CPU per 100 ms wall period (2 cores) and **freezes the entire cgroup** upon hitting the cap—even on an otherwise idle 64-core node.

**Worked math — why p999 hits exact 100 ms cliffs.** Give a JVM pod `cpu.max = "200000 100000"` (2-core limit) with **16 active threads** (Tomcat + G1 GC + Netty):

```text
  quota = 200 ms, period = 100 ms, 16 active threads
  ────────────────────────────────────────────────────
  16 threads × 12.5 ms wall time = 200 ms CPU burned!

  t=0 ms       t=12.5 ms                     t=100 ms
  ├────────────┼─────────────────────────────┤
  │ 16 threads │  THROTTLED: 87.5 ms FREEZE  │ refill
  │ burn quota │  every thread runnable, 0%  │
  └────────────┴─────────────────────────────┘
```

On wide hosts, per-CPU pre-allocation makes this even sharper. Each core grabs quota in chunks of **`sched_cfs_bandwidth_slice` (5 ms default)**. If 40 JVM threads wake across 40 cores on a 64-core node, those 40 CPUs immediately claim `40 × 5 ms = 200 ms`. Even if each thread only does 2 ms of real work (`80 ms` total), `120 ms` stays stranded on idle cores—freezing the pod for **98 ms** until the period rolls over.

**Four fixes, in priority order:**
1. **Delete Kubernetes CPU `limits`; keep CPU `requests` (and memory `limits`).** CPU is compressible; `cpu.weight` protects neighbors under contention without self-inflicted freezes.
2. **Right-size JVM thread pools to your quota.** Verify container detection via `java -XshowSettings:system -version` (or `-XX:ActiveProcessorCount`) so G1 GC, Netty, and `ForkJoinPool` don't size for 64 host cores.
3. **Set `cpu.max.burst`** (up to `quota`) so quiet periods bank unused budget to absorb spikes smoothly.
4. **Lower `sched_cfs_bandwidth_slice_us`** (e.g., `1000` µs) if hard limits are mandated, trading slightly higher global-pool lock traffic for less stranded quota.

### 3.4 Real-Time Classes, Core Isolation & `sched_ext`

**Real-time means *predictable*, not *faster*.** `SCHED_FIFO` (runs until blocking, yielding, or preemption by a higher priority 1–99) and `SCHED_RR` (adds a round-robin quantum among equal priorities) strictly preempt EEVDF. Two hazards dominate: **priority inversion** (fix with `PTHREAD_PRIO_INHERIT` mutexes, `PREEMPT_RT`, or lock-free ring buffers—see [Chapter 09](09-lock-free-rcu-and-ring-buffers.md)) and **runaway spin loops** that lock out `sshd`. Linux enforces **`sched_rt_runtime_us = 950000`** per `sched_rt_period_us = 1000000` (95% cap per CPU, reserving 5% for fair tasks; `-1` disables it on isolated cores).

**`SCHED_DEADLINE`** outranks FIFO/RR and enforces a contract via Global Earliest Deadline First (GEDF) and a Constant Bandwidth Server (CBS):

```c
struct sched_attr attr = {
    .size           = sizeof(attr),
    .sched_policy   = SCHED_DEADLINE,
    .sched_runtime  =  2 * 1000 * 1000, /*  2 ms CPU  */
    .sched_deadline =  8 * 1000 * 1000, /* within 8ms */
    .sched_period   = 10 * 1000 * 1000, /* every 10ms */
};
syscall(SYS_sched_setattr, 0, &attr, 0);
```

Admission control refuses over-subscribed workloads with `EBUSY` if `Σ(runtime_i / period_i) ≥ M × 0.95` (and guarantees schedulability only when total utilization stays under `M - (M - 1) × U_max`, where `U_max` is the heaviest task's utilization). Unlike FIFO, CBS throttles any task exceeding its Worst-Case Execution Time (WCET).

**Core isolation is a 5-layer subtractive stack.** Pinning a thread with `taskset` or `sched_setaffinity()` stops scheduler migrations, not kernel interruptions:

```text
  ┌───────────────────────────────────────────────────┐
  │ 4. Affinity  taskset / sched_setaffinity (1 CCD!) │
  ├───────────────────────────────────────────────────┤
  │ 3. No tick   nohz_full=4-15 + pin workqueue mask  │
  ├───────────────────────────────────────────────────┤
  │ 2. No RCU    rcu_nocbs=4-15 (offload callbacks)   │
  ├───────────────────────────────────────────────────┤
  │ 1. No bal.   isolcpus=domain,managed_irq,4-15     │
  │              OR cgroup cpuset.cpus.partition=     │
  │                 isolated (dynamic, no reboot!)    │
  ├───────────────────────────────────────────────────┤
  │ 0. No IRQs   irqaffinity=0-3 / smp_affinity_list  │
  └───────────────────────────────────────────────────┘
```

`isolcpus` is irreversible until reboot; prefer dynamic cgroup v2 `cpuset.cpus.partition` (`member` = shared, `root` = exclusive but balanced, `isolated` = exclusive and un-balanced). Also note that `nohz_full` only kills the 1000 Hz tick when **exactly one runnable task** exists, no POSIX CPU timers are armed, Read-Copy-Update (RCU) callbacks are offloaded, and `/sys/devices/virtual/workqueue/cpumask` is pinned to housekeeping CPUs (see [Chapter 20](../06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md) for the complete playbook).

**`sched_ext` (upstream since 6.12, production-ready).** Load an Extended Berkeley Packet Filter (eBPF) scheduler at runtime via `struct_ops` (see [Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)) without rebooting:

```text
  userspace                  kernel (ext_sched_class)
  ┌────────────┐   bpf()   ┌──────────────────────────┐
  │ scx_lavd / │── load ──▶│ ops.select_cpu()         │
  │ scx_layered│◀─ stats ──│ ops.enqueue() / dispatch │
  └────────────┘           └────────────┬─────────────┘
                                        ▼
                           ┌──────────────────────────┐
                           │ DSQs: LOCAL / GLOBAL /   │
                           │ custom FIFO or vtime     │
                           └──────────────────────────┘
  watchdog stall or error ─▶ abort, revert to EEVDF!
```

A kernel watchdog aborts any stalled or buggy BPF scheduler and reverts every task cleanly to EEVDF with zero panic (`SysRq-S` forces unload; `SCX_OPS_SWITCH_PARTIAL` enables gradual opt-in). Production schedulers ship in `scx` packages across Ubuntu, Fedora, Arch, CachyOS, and openSUSE—including `scx_layered` (Meta), `scx_lavd` (Valve/Igalia SteamOS), `scx_bpfland` (interactive-first), and `scx_cosmos` (locality and GPU-NUMA-aware). Hierarchical **sub-schedulers** (`CONFIG_EXT_SUB_SCHED`, up to 4 cgroup levels deep) allow different policies per tenant cgroup on one host.

## 4. In Production & Live Inspection

- **Meta (`scx_layered`):** On a p99-sensitive fleet workload at ~40% CPU, confining background cgroups onto dedicated utilization-capped cores yielded **>5% fleet throughput gain**. When a bug crashed `scx_layered` fleet-wide, every machine fell back cleanly to the default fair scheduler with zero incidents.
- **Valve & Igalia (`scx_lavd`):** Identifies cooperating waker/wakee chains and tracks futex ownership so lock holders aren't preempted, lifting low-1% frame times on SteamOS.
- **ScyllaDB, LMAX Disruptor & HFT:** One shard/thread pinned per physical core within a single AMD CCD, paired with isolated cores and busy-polling so the scheduler stays off the hot path permanently.
- **Go goroutines, Java Virtual Threads & Tokio:** Userspace M:N schedulers eliminate blocking I/O switches, but OS carrier threads still obey kernel scheduling—cgroup throttling freezes virtual threads just as hard as platform threads.

**Live inspection commands:**

```bash
# 1. Runqueue wait via Pressure Stall Information (PSI)
# (some avg10 > a few % means CPU contention)
cat /sys/fs/cgroup/<slice>/cpu.pressure
# some avg10=17.42 avg60=12.03 avg300=8.51 total=44913217
grep -E 'wait_sum|nr_involuntary' /proc/<tid>/sched
runqlat-bpfcc 10 1

# 2. cgroup throttling signature
cat /sys/fs/cgroup/<slice>/cpu.stat
# nr_periods 8817 | nr_throttled 2214 | throttled_usec ..

# 3. Longest waits & cross-core migrations
perf sched record -- sleep 5
perf sched latency --sort max
perf stat -e context-switches,cpu-migrations -p <pid>

# 4. Affinity, RT policy & EEVDF tunables
taskset -pc <pid>
chrt -p <pid>
cat /sys/kernel/debug/sched/base_slice_ns
cat /sys/kernel/debug/sched/features

# 5. Dynamic isolated cpuset + workqueue pin
echo "4-7"    > /sys/fs/cgroup/hot/cpuset.cpus
echo isolated > /sys/fs/cgroup/hot/cpuset.cpus.partition
echo 0-3      > /sys/devices/virtual/workqueue/cpumask

# 6. sched_ext live status
cat /sys/kernel/sched_ext/state
cat /sys/kernel/sched_ext/root/ops
scxtop
```

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **Kubernetes CPU limits on latency-sensitive services:** The #1 self-inflicted tail-latency bug in backend fleets. Keep memory limits and CPU `requests`; drop CPU `limits` unless strict multi-tenant caps are required (and then pair with `cpu.max.burst`).
- **Pinning without moving IRQs and workqueues:** Pinning a service to CPUs 4–7 without steering IRQs, RCU callbacks, and the global workqueue mask leaves sub-ms spikes intact while preventing burst spillover (Erlang-C queueing explodes on isolated pools).
- **`SCHED_FIFO` + `sched_rt_runtime_us = -1`:** One tight loop without a blocking call permanently wedges the core—including `sshd` and agents. Reserve for isolated HFT/control cores with out-of-band console access.
- **`Thread.setPriority()` in Java:** A silent no-op on Linux unless `-XX:+UseThreadPriorities -XX:ThreadPriorityPolicy=1` runs as root. Use cgroups (`cpu.weight`), `OpenHFT/Java-Thread-Affinity`, or JNI `sched_setattr()` instead.
- **Premature `sched_ext` or `PREEMPT_RT`:** `PREEMPT_RT` trades 5–15% throughput for hard real-time bounds; `isolcpus` sacrifices elasticity. For 95% of web services, checking `cpu.pressure` (PSI), removing CPU limits, and right-sizing thread pools beats custom schedulers every time.

## 6. 60-Second Cheat Sheet

- **Latency = service + wait:** Profilers hide runqueue wait; check `cpu.pressure` (PSI) and `runqlat-bpfcc` first.
- **EEVDF decouples fairness from urgency:** Eligible iff `lag = w_i × (V - v_i) ≥ 0`; among eligible tasks, earliest virtual deadline `vd_i = ve_i + r_i/w_i` wins. Eligibility always beats deadline.
- **Lower wake latency without stealing CPU:** Set a custom slice (`100 µs–100 ms`) via `sched_setattr()` on `SCHED_NORMAL`; `nice` moves share (1.25×/step), slice moves deadline.
- **Migrations kill caches:** Context switches cost ~1–5 µs; migrating across an AMD CCD or NUMA node costs 100s of µs to ms in L3/TLB refills (`migration_cost_ns = 500 µs` guards hot tasks).
- **Weight vs quota:** `cpu.weight` (k8s `requests`) is soft under contention; `cpu.max` (k8s `limits`) hard-freezes all threads when 16 threads burn 200 ms in 12.5 ms—alert on `nr_throttled` in `cpu.stat`.
- **Real-time classes:** `SCHED_FIFO`/`RR` preempt EEVDF under a 95% RT throttler guard; `SCHED_DEADLINE` enforces `runtime/deadline/period` with `EBUSY` admission control.
- **Isolation is 5 layers:** IRQ steering + `isolated` cpuset (or `isolcpus`) + `rcu_nocbs` + `nohz_full` (plus workqueue `cpumask`) + single-CCD thread pinning.
- **`sched_ext` makes scheduling pluggable:** Loadable eBPF policies (`scx_layered`, `scx_lavd`, `scx_bpfland`, `scx_cosmos`, plus cgroup sub-schedulers) auto-revert to EEVDF via watchdog on fault.

---

**Previous:** [06. Syscalls, Interrupts & Context Switches](06-syscalls-interrupts-and-context-switches.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [08. Memory Models, Barriers & Futexes](08-memory-models-barriers-and-futexes.md)
