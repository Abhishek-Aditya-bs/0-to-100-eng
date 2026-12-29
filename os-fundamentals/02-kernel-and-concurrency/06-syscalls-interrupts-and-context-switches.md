[← OS Fundamentals Index](../README.md) · Chapter 06 of 21 · Track: Kernel & Concurrency

# 06. Syscalls, Interrupts & Context Switches

> **Every unexplained tail-latency spike lives at the Ring 3 ↔ Ring 0 boundary.** Linux runs one schedulable unit (`task_struct`), and user-space profilers only see the fraction of time spent in your bytecode or machine instructions. Nearly every mysterious p99.9 cliff comes from three transitions across that privilege line: a **syscall**, a hardware or software **interrupt** hijacking your core, or a **context switch** evicting your warm caches.

Target baseline: modern production Linux (**6.12 / 6.18 / 7.3 LTS** and **7.4 mainline**), **JDK 25 LTS / JDK 27**.

---

## 1. The Engineering Problem

Consider a Spring Boot microservice sitting behind an API gateway. It reads an HTTP request off a socket, queries Redis and Postgres, publishes an event to Kafka, and writes a response. At 20,000 requests/second, p99 latency is 4 ms—yet p99.9 spikes to 190 ms.

An `async-profiler` flame graph shows nothing hot in Java: no runaway allocation, no heavy lock contention. Then you run `top` and see why your profiler was blind:

```text
%Cpu(s): 41.2 us, 38.9 sy,  0.0 ni, 14.1 id,
          0.0 wa,  0.0 hi,  5.8 si,  0.0 st
```

Only 41.2% of the machine is running your Java code (`us` = user time). **38.9% is executing kernel code on your behalf** (`sy` = system time), and **5.8% is running deferred interrupt handlers** (`si` = softirq, usually network packet processing). Nearly half your CPU budget is spent in code you did not write and your application profiler cannot see.

Three boundary mechanics explain almost all of that invisible bill:

- **Syscall doorway tax:** Entering and exiting the kernel costs hundreds of nanoseconds per call—often more than copying a small socket buffer.
- **Asynchronous core hijacks:** Network Interface Card (NIC) and Non-Volatile Memory Express (NVMe) interrupts steal cycles on whichever core receives them, unbilled to your container.
- **Cold-cache context switches:** Swapping threads directly takes ~1–3 µs, but refilling an evicted L1/L2/L3 cache and Translation Lookaside Buffer (TLB) working set silently costs 10–70 µs afterward.

---

## 2. The Mental Model in One Picture

The kernel is not a separate background process you can `kill`. It is a privileged library that **borrows your thread** on the same CPU core, plus interrupt handlers that can preempt any core at an instruction boundary.

```text
  ONE CPU CORE — 100 µs of wall time
  ───────────────────────────────────────────────────────
  Ring 3  ██████░░░░░░██████░░░████░░░░░░░░██████
  (user)  your app code
  Ring 0  ░░░░░░██████░░░░░░███░░░░████████░░░░░░
  (kern)        read()      IRQ    schedule()
  ───────────────────────────────────────────────────────
          ▲     ▲     ▲     ▲      ▲
        user  enter  ret   hard/  context switch
        code  sys-  sys-   soft   (core handed
              call  call   IRQ     to task B)
```

Control crosses the privilege boundary through exactly three doorways:

| Doorway | Trigger | Direct Cost | Indirect Cost |
| :--- | :--- | :--- | :--- |
| **Syscall** | App (`read`, `futex`) | ~150–400 ns | TLB walks, resched |
| **Interrupt** | Hardware (NIC, NVMe) | ~1–10 µs | Softirq burst, steal |
| **Ctx Switch** | Block or preemption | ~1–3 µs | 10–70 µs cold cache |

Think of the kernel as a mandatory servlet filter chain running at hardware Ring 0. Every `read()` invokes it explicitly; every hardware interrupt is an unregistered filter hijacking whatever request thread happened to occupy that core.

---

## 3. How It Actually Works

### 3.1 The Syscall Path: x86-64, ARM64 & vDSO

When your thread calls `write(fd, buf, 512)`, the `syscall` instruction triggers hardware microcode followed by kernel entry assembly:

```text
  USER (Ring 3)
   rax=1 (__NR_write), rdi=fd, rsi=buf, rdx=512
   └─► syscall
  ── CPU MICROCODE ──────────────────────────────────────
   RCX ← RIP; R11 ← RFLAGS; RIP ← MSR_LSTAR
   RFLAGS &= ~MSR_SFMASK (mask IRQs); CPL: 3 → 0
   (Note: hardware does NOT switch the stack pointer!)
  ── entry_SYSCALL_64 ───────────────────────────────────
   swapgs                 (GS base → per-CPU kernel area)
   save user RSP; load per-CPU kernel stack RSP
   KPTI: mov CR3, kernel_pgd (kernel page tables)
   push pt_regs; Spectre mitigations (IBRS/retpoline/RSB)
  ── do_syscall_64 ──────────────────────────────────────
   seccomp BPF filter, audit, ptrace, tracepoints
   regs->ax = sys_call_table[nr](regs)  → ksys_write()
  ── exit_to_user_mode_loop ─────────────────────────────
   if TIF_NEED_RESCHED → schedule()  (hidden ctx switch!)
   deliver signals / task_work
   KPTI: mov CR3, user_pgd; MDS VERW clear; pop pt_regs
   swapgs; sysretq (RIP ← RCX, RFLAGS ← R11, Ring 3)
```

Notice the trap inside `exit_to_user_mode_loop`: your `write()` may copy 200 bytes into a non-blocking socket buffer in 1 µs, yet on exit the kernel sees `TIF_NEED_RESCHED` and calls `schedule()`. That is why a "fast" non-blocking syscall occasionally shows 300 µs latency.

**ARM64 & Intel FRED.** On ARM64 servers (such as AWS Graviton), user space enters via `svc #0` (Supervisor Call) and returns with `eret`. ARM64 splits page-table roots into `TTBR0_EL1` (user) and `TTBR1_EL1` (kernel) with hardware Address Space Identifiers (ASIDs), avoiding x86's expensive dual-`CR3` dance on modern silicon. On x86-64, Intel's **Flexible Return and Event Delivery (FRED)**—supported in Linux 6.9+ and production 6.12/6.18/7.3 LTS kernels—replaces legacy Interrupt Descriptor Table (IDT), `IRET`, `SWAPGS`, and Interrupt Stack Table (IST) hacks with `LKGS` and `ERETS`/`ERETU`, cutting transition latency and closing half-swapped entry bugs.

**Where syscall entry cost actually goes.** Every Ring 3 → Ring 0 trip pays fixed microcode (~50–100 cycles for `syscall`), `swapgs` + stack swap, ~20 register stores/loads for `struct pt_regs`, optional `seccomp` Berkeley Packet Filter (BPF) rules, and CPU speculation mitigations: Indirect Branch Restricted Speculation (IBRS), Return Stack Buffer (RSB) stuffing, and Microarchitectural Data Sampling (MDS) `VERW` clears. On top of that sits Kernel Page-Table Isolation (KPTI), the Meltdown mitigation that unmaps kernel memory from user page tables and forces two `CR3` writes per syscall.

Historically, writing `CR3` flushed the entire TLB. Hardware Process-Context Identifiers (PCID) tag TLB entries by address space so `CR3` switches preserve cached translations. Measurements from Netflix Xeon/EC2 fleets demonstrate the cliff (fraction of cycles spent on page-table walks):

| Configuration | Data-TLB Walks | Instr-TLB Walks |
| :--- | :--- | :--- |
| KPTI off | 0.23% | 0.01% |
| KPTI on, no PCID | 2.91% | 2.21% |
| KPTI on + PCID | 0.22% | 0.32% |
| KPTI + PCID + 2 MiB huge | 0.00% | 0.22% |

Without PCID, instructions-per-cycle collapsed from 0.86 to 0.10 (an 8.6× slowdown from TLB misses alone). Because mitigation sets and `seccomp` profiles vary by host, two boxes running the same kernel can differ by 3× on empty-syscall cost—always measure on target hardware.

**Worked math — syscall rate sets your tax.** Overhead scales linearly with syscalls per core per second (`overhead = rate × delta_ns ÷ 1e9`). At <10k syscalls/s per core, KPTI overhead is <0.5%; at 75k/s (MySQL OLTP) it hits ~5%; above 210k/s it reaches up to 25%.

Suppose one core of your Spring service handles 50,000 req/s at 6 syscalls/req (shared `epoll_wait`, two `read`s, two `write`s, one `futex` wake):

```text
  rate = 50,000 req/s × 6 = 300,000 syscalls/s per core
  Measure empty doorway E via getppid() loop: E = 350 ns
  doorway_cost = 300,000 × 350 ns = 105 ms/s = 10.5% core

  Batch 32 ops per io_uring_enter():
  new_rate = 300,000 ÷ 32 ≈ 9,375 syscalls/s
  new_cost = 9,375 × 350 ns = 3.28 ms/s = 0.33% core
```

Amortizing one kernel entry across 32 operations shrinks doorway burn from 10.5% of a core to 0.33%—the core economic case for `io_uring` (see [Chapter 13](../03-storage-and-networking/13-io-uring-and-modern-async-io.md)).

**vDSO: the syscall that never leaves Ring 3.** Calling `System.nanoTime()` or `clock_gettime()` millions of times per second would burn a third of a core if it crossed Ring 0. Instead, at `execve()`, the kernel maps two special pages into every process (located via `getauxval(AT_SYSINFO_EHDR)`): the **Virtual Dynamic Shared Object (vDSO)** executable library and a read-only `vvar` data page containing live kernel timekeeping state.

```text
  clock_gettime(CLOCK_MONOTONIC) → __vdso_clock_gettime
   1. seq = READ_ONCE(vvar->seq); if (seq & 1) retry
   2. cycles = rdtsc()              (Ring 3 instruction)
   3. ns = ((cycles - cycle_last) * mult) >> shift
   4. if (vvar->seq != seq) goto 1  (lock-free seqlock)
   5. return (~20 ns, ZERO ring transitions)
```

On x86-64, vDSO exports `__vdso_clock_gettime`, `__vdso_gettimeofday`, `__vdso_time`, and `__vdso_getcpu` (used by NUMA-aware allocators); ARM64 exports `__kernel_clock_gettime`, `__kernel_gettimeofday`, `__kernel_clock_getres`, and `__kernel_rt_sigreturn`. **The silent cliff:** vDSO only stays in Ring 3 when the clocksource is an invariant CPU Time Stamp Counter (TSC). If the kernel demotes the clocksource to `hpet` or `acpi_pm` on a noisy VM, `clock_gettime()` silently traps into a real syscall—10× slower with zero app errors. See [Chapter 18](../05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md) for the full clocksource and PTP deep dive.

---

### 3.2 Interrupts: Hardirqs, Softirqs, `ksoftirqd` & Threaded IRQs

Modern 100 Gbps NICs and NVMe drives do not pull legacy physical wires. They use **Message Signaled Interrupts Extended (MSI-X)**—writing directly to a memory-mapped interrupt address—routed via the x86 Advanced Programmable Interrupt Controller (APIC) or ARM64 Generic Interrupt Controller (GIC) to a target CPU core. Linux represents each IRQ line with a `struct irq_desc` pairing a flow handler (modern APIC/GIC uses lockless `handle_fasteoi_irq` instead of legacy level/edge masking) with `irq_chip` controller primitives (`irq_ack`, `irq_mask`, `irq_eoi`). Each NIC receive queue gets its own MSI-X vector.

Because a hardware interrupt runs with interrupts masked on that core and **cannot sleep**, Linux splits interrupt handling in two:

```text
  Device writes MSI-X → APIC/GIC interrupts CPU core
         │
         ▼
  ┌───────────────────────────────────────────────────┐
  │ TOP HALF (hardirq) — IRQs off, cannot sleep       │
  │  • Ack hardware & mask line                       │
  │  • Mark pending work (raise_softirq / wake thread)│
  │  • Exit in a few microseconds                     │
  └────────────────────────┬──────────────────────────┘
                           ▼
  ┌───────────────────────────────────────────────────┐
  │ BOTTOM HALF — IRQs enabled, does real work        │
  │  • Softirq: 10 fixed per-CPU vectors (NET_RX,     │
  │    NET_TX, TIMER, BLOCK, HRTIMER, SCHED, RCU...)  │
  │  • Threaded IRQ: dedicated schedulable kthread    │
  │  • Workqueue: kthread pool that CAN sleep         │
  └───────────────────────────────────────────────────┘
```

Ten compile-time softirq vectors run per CPU (priority order: `HI`, `TIMER`, `NET_TX`, `NET_RX`, `BLOCK`, `IRQ_POLL`, `TASKLET`, `SCHED`, `HRTIMER`, `RCU`). Two properties cause frequent production outages:

1. **Core locality:** A softirq runs on **whichever CPU took the hardirq**. If all NIC MSI-X vectors map to CPU 3, CPU 3 pegs at 60% `si` while eleven sibling cores sit idle.
2. **Unbilled preemption:** Softirqs preempt user threads immediately, bypass cgroup CPU accounting, and charge their execution time directly to whatever unlucky task was running.

**When `ksoftirqd/N` takes over.** Softirqs normally run at the tail of a hardirq (`irq_exit()`). If softirq processing loops more than 10 times or runs past ~2 ms, the kernel stops hijacking user space and wakes `ksoftirqd/N`—a normal `SCHED_OTHER` per-CPU kernel thread. Now packet processing competes for CPU time with application threads and can get starved under heavy load. Seeing `ksoftirqd` at the top of `top` is a *symptom* of interrupt saturation, never the root cause.

**Threaded IRQs & `PREEMPT_RT`.** Drivers calling `request_threaded_irq()` (often with `IRQF_ONESHOT` to keep the line masked until completion) reduce the hardirq to returning `IRQ_WAKE_THREAD` and move processing into a real kernel thread that can be pinned and prioritized (`SCHED_FIFO`). Upstream **Linux 6.12 LTS** merged core `PREEMPT_RT` support, forcing almost all interrupt handlers into threads and converting spinlocks into sleeping locks. Worst-case preemption latency drops from milliseconds to single-digit microseconds, at the cost of extra context switches and slightly lower peak throughput.

---

### 3.3 NAPI: Why 100 Gbps NICs Switch From IRQ to Poll

Interrupt-per-packet is arithmetically impossible at modern line rates. Minimum Ethernet frames are 64 bytes plus 20 bytes of preamble and inter-frame gap (84 bytes = 672 bits on the wire):

```text
  10 GbE max rate = 10e9 bits/s ÷ 672 bits = 14.88 Mpps
  At 2 µs per hardirq:
  14.88e6 pkt/s × 2 µs = 29.8 CPU-seconds per second!
```

Handling one 10 GbE link with an interrupt per packet would consume 30 full CPU cores (300 cores at 100 GbE) doing nothing but acknowledging IRQs—a collapse called **receive livelock**.

Linux prevents this with **New API (NAPI)** hybrid polling:

1. The first packet fires a hardirq; the top half **masks the NIC IRQ** and calls `napi_schedule()`.
2. `NET_RX_SOFTIRQ` calls the driver's `poll(budget)` loop (default driver budget: **64 packets** per poll; global caps: `netdev_budget = 300` packets and `netdev_budget_usecs = 2000` µs per softirq pass).
3. The IRQ stays masked while packets remain (`irqs_per_sec ≈ packets_per_sec ÷ packets_per_poll`—the same batching principle as Kafka's `max.poll.records`).
4. Only when the ring drains does `napi_complete_done()` re-enable hardware interrupts.

Modern kernels also support deferred-IRQ timers (`gro_flush_timeout` + `napi_defer_hard_irqs`), application-driven `epoll` busy-poll with `irq-suspend-timeout` (suspending IRQs completely while `epoll_wait()` finds work), and threaded NAPI (`/sys/class/net/<dev>/threaded`, creating schedulable `napi/<if>-<id>` kthreads). See [Chapter 11](../03-storage-and-networking/11-network-rx-tx-path-napi-and-steering.md) for the full RX/TX queue, steering, and NAPI tuning deep dive.

---

### 3.4 Anatomy of a Context Switch: Direct vs Indirect Cost

Saying "a context switch takes 1–2 µs" hides 95% of the bill. Total cost is `T_switch = T_direct + T_indirect`.

Switches happen for two reasons: **voluntary** (your thread blocked on I/O, `futex`, or sleep) or **involuntary** (preempted by a timer tick or higher-priority wakeup). Inside `__schedule()`:

```text
  Task A running (voluntary block or IRQ preemption)
         │
         ▼
  __schedule()
   ├─ pick_next_task()   (EEVDF red-black tree walk)
   └─ context_switch(rq, A, B)
       ├─ switch_mm_irqs_off(A->mm, B->mm)
       │   • Same mm (threads in same process)? NO-OP!
       │   • Different process? Write CR3 (+ PCID tag)
       │     (TLB flush if no PCID; possible IPI)
       └─ switch_to(A, B) → __switch_to_asm
           • Push A's callee-saved regs on A's stack
           • Save RSP → A->thread.sp; load B->thread.sp
           • Pop B's callee-saved regs
           • FPU/AVX/AMX state via XSAVES/XRSTORS
         │
         ▼
  Task B resumes user mode → PAYS INDIRECT CACHE COST
```

That single `if (A->mm == B->mm)` branch in `switch_mm_irqs_off()` is the mechanical reason threads switch faster than processes: no `CR3` write and no TLB invalidation.

**Direct cost.** Classic pipe ping-pong benchmarks measure **~1.2–1.5 µs** pinned to one core and **~2.2 µs** unpinned (including wakeup path)—roughly 7–10× slower than a user-space Go goroutine or Java virtual-thread switch (~170 ns).

**Indirect cost (worked math).** While Task A ran, it evicted Task B's hot 48 KiB L1d / 1 MiB L2 working set. Suppose Task B's active per-request state is **256 KiB** (`256 KiB ÷ 64 B = 4,096` cache lines), and an out-of-order core overlaps **10 concurrent misses** (Memory-Level Parallelism = 10):

```text
  Refill from L3 (~40 ns):
   4,096 × (40 ns ÷ 10)  =  16.4 µs  (~10× direct cost)

  Refill from local DRAM (~90 ns):
   4,096 × (90 ns ÷ 10)  =  36.9 µs

  Cross-socket NUMA DRAM (~150 ns):
   4,096 × (150 ns ÷ 10) =  61.4 µs  (+ TLB & BPU misses)
```

Even before counting branch-predictor warm-up on a large JVM, cache refilling adds **16–61+ µs** per switch. Treat this as an order-of-magnitude bound: it is an upper bound if Task B skips half its working set or hardware prefetchers hide misses, and a lower bound once TLB and branch-predictor warm-up are added. Every microsecond of tuning effort belongs on eliminating unnecessary switches and CPU migrations (see [Chapter 07](07-scheduling-eevdf-cgroups-and-isolation.md)).

**Diagnosing voluntary vs involuntary switches (`/proc/<pid>/status`):**

| Voluntary | Involuntary | Likely Root Cause |
| :--- | :--- | :--- |
| High | Low | Normal I/O wait or lock wait |
| Low | High | CPU oversubscription / cgroup cap |
| High | High | Lock convoying (futex thrash) |

When both counters explode together, threads block on a contended `futex`, wake briefly, and get preempted—a concurrency bug ([Chapter 08](08-memory-models-barriers-and-futexes.md)), not a scheduler bug.

---

## 4. In Production & Live Inspection

Real systems design explicitly around these three costs: **Redis** and **ScyllaDB** pin single-threaded shards to dedicated cores to drive context switches toward zero; **LMAX Disruptor** eliminates `futex` syscalls between stages via lock-free ring buffers; **Kafka** batches socket writes and uses `sendfile()` to slash syscall rates; **ClickHouse** aligns worker threads to physical cores to avoid involuntary cache thrash.

Run this ordered triage sweep whenever `top` shows elevated `sy`, `si`, `hi`, or unexplained p99.9 spikes:

| Symptom | First Command | What to Look For |
| :--- | :--- | :--- |
| High `%sys` | `perf trace -s -p PID` | Dominant syscall rate |
| High `%soft` | `mpstat -P ALL 1` | Single core pegged `si` |
| `ksoftirqd` hot | `/proc/net/softnet_stat` | Growing col 3 (drops/cap) |
| High `cs` | `pidstat -w -p PID 1` | `nvcswch/s` vs `cswch/s` |

```bash
# 1. Per-core us/sy/hi/si breakdown (spot CPU 3 pegged)
mpstat -P ALL 1

# 2. Live hardware & software interrupt deltas by core
watch -n1 'grep -E "eth0|nvme" /proc/interrupts'
watch -n1 cat /proc/softirqs
cat /proc/irq/142/smp_affinity_list

# 3. System-wide interrupt (in) & context-switch (cs) rate
vmstat 1

# 4. Voluntary vs involuntary switches & scheduler wait
pidstat -w -p <PID> 1
perf stat -e context-switches,cpu-migrations \
  -p <PID> -- sleep 5
perf sched latency --sort max

# 5. Low-overhead syscall census (5s) — safe in prod
perf trace -s -p <PID> -- sleep 5
perf top -e raw_syscalls:sys_enter

# 6. Verify vDSO clocksource (want "tsc", NOT hpet/acpi)
cat /sys/devices/system/clocksource/clocksource0/\
current_clocksource
dmesg | grep -i clocksource
```

To verify whether `clock_gettime()` is secretly trapping out of vDSO in **staging or dev**, run `strace -c -e trace=clock_gettime ./yourapp`—zero hits proves vDSO is active. For live production latency histograms or off-CPU flame graphs without restart overhead, attach `bpftrace` to `raw_syscalls:sys_enter` / `sys_exit` or run BCC's `offcputime -p <PID> 10` (see [Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)).

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **Never attach `strace` to a hot production process.** `strace` uses `ptrace(PTRACE_SYSCALL)`, stopping the tracee and forcing **two extra full context switches** to the tracer on every single syscall. On a 100k syscalls/s microservice, `strace -c` degrades throughput 10–50× and can trip load-balancer health checks. Always use `perf trace` or eBPF in production.
- **`irqbalance` vs manual IRQ pinning.** On general-purpose Kubernetes fleets, `irqbalance` usefully spreads IRQs across cores. On latency-sensitive nodes (trading engines, Redis, ScyllaDB), `irqbalance` silently migrates NIC queues onto your isolated application cores. Stop `irqbalance` (or ban your app cores in its config) and pin MSI-X queues to dedicated housekeeping cores—never letting all queues pile onto CPU 0 or CPU 3.
- **Thread-per-request storms vs event loops & virtual threads.** Spawning 2,000 Tomcat threads on 16 cores guarantees involuntary preemption storms and 30–50 µs cache-refill penalties per switch. Event loops (Netty, Envoy) and user-space schedulers (Go goroutines, Java 25 virtual threads) cut context-switch cost to ~170 ns—**but they do not reduce syscall doorway cost or hardware interrupts**. A virtual-thread app making 300k blocking syscalls/s still loses 10.5% of its core at the Ring 0 boundary unless paired with batched async I/O (`io_uring`).
- **When NOT to bypass the kernel or enable `PREEMPT_RT`.** Microkernels (seL4) pay Inter-Process Communication (IPC) round trips per driver call; unikernels forfeit `perf` and standard ops tooling; Data Plane Development Kit (DPDK) burns dedicated 100% polling cores and forces a user-space TCP stack; `PREEMPT_RT` lowers peak throughput via threaded IRQ switches. Before leaving Linux defaults, verify whether modern LTS features—`io_uring`, NAPI busy-poll / `irq-suspend-timeout`, or BPF pluggable scheduling (`sched_ext`, upstream since 6.12)—already solve your latency budget.

---

## 6. 60-Second Cheat Sheet

- **One core, three doorways:** Kernel code borrows your thread via **syscalls**, hijacks it via **interrupts**, or swaps it out via **context switches**.
- **Syscall math:** `overhead = syscalls/s × doorway_ns ÷ 1e9`. At 300k/s and 350 ns, entry/exit alone burns 10.5% of a core; batching 32 ops (`io_uring`) cuts it to 0.33%.
- **KPTI needs PCID:** Without PCID, KPTI `CR3` flips flush the TLB and can slash IPC by >8×; check ARM64 `TTBR0`/`TTBR1` or x86 FRED on newer silicon.
- **vDSO stays in Ring 3:** `clock_gettime()` and `getcpu()` read `vvar` + `rdtsc` via a seqlock (~20 ns) *only* if `current_clocksource` is `tsc`.
- **Softirqs stick to the IRQ core:** Unbalanced MSI-X vectors peg one core's `%soft`; if `irq_exit()` exceeds 10 loops or ~2 ms, work spills into `ksoftirqd/N`.
- **NAPI beats receive livelock:** 10 GbE hits 14.88 Mpps; NAPI masks the IRQ and polls in 64-packet batches so `irqs/s ≈ pkts/s ÷ pkts/poll`.
- **Context switches hurt indirectly:** Direct switch is ~1–3 µs (threads skip `CR3` write); indirect L1/L2/L3 + TLB refill costs 16–61+ µs.
- **Prod triage rule:** Run `perf trace -s` (never `strace`), `mpstat -P ALL 1`, and `pidstat -w 1` before touching application code.

---

**Previous:** [05. Tasks, clone/fork, COW & Containers](05-tasks-clone-fork-and-containers.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [07. CPU Scheduling: EEVDF, Cgroups & Isolation](07-scheduling-eevdf-cgroups-and-isolation.md)
