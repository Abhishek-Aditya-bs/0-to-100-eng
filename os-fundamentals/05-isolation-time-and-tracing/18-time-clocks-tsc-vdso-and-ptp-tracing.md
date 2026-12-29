[← OS Fundamentals Index](../README.md) · Chapter 18 of 21 · Track: Isolation, Time & Tracing

# 18. Time, Clocks (TSC/vDSO/PTP) & Tracing

> **A timestamp is not a raw fact—it is a computation.** Every latency metric subtracts two readings produced by a hardware counter, a kernel scale factor, a sync daemon, and a syscall-avoidance trick. Worse, a standard CPU flame graph only samples threads *on* a core, leaving you blind to the **off-CPU** half where your p99.9 tail actually lives.

---

## 1. The Engineering Problem

A Spring Boot service consumes from Kafka, enriches against Redis, and writes to Postgres. Your dashboard says p99 is 8 ms; a downstream team's trace says your service took 340 ms. Both graphs are "correct" for four common reasons:

1. **Wall-clock durations across a step:** Measuring elapsed time with `System.currentTimeMillis()` or `Instant.now()` reads `CLOCK_REALTIME`. When a Network Time Protocol (NTP) daemon steps the wall clock backward after a network partition heals, durations go negative or jump by 400 ms.
2. **Cross-host clock skew:** Plain NTP over a busy wide-area network drifts by 10–20 ms. Jaeger or Grafana Tempo faithfully draws a child span starting *before* its parent, disguising clock skew as network latency.
3. **Unaligned timelines:** `perf` defaults to per-CPU `sched_clock`, while application logs print wall time. Matching a 14:32:07.418 log spike against a kernel profile becomes eyeballing and guesswork.
4. **Blind spots and observer effect:** Timestamping every iteration of an 8 ns loop with a 25 ns `clock_gettime()` turns instrumentation into 75% of the workload—and an on-CPU flame graph misses threads parked on futexes, sockets, or runqueues.

Debugging tail latency without knowing *which counter, which scale factor, which sync daemon, and which tracer clock* you subtracted is debugging with the lights off.

---

## 2. The Mental Model in One Picture

Linux timekeeping is a five-layer stack disciplined from the side by a sync daemon and queried by both your code and kernel tracers:

```text
  +----------------------------------------------------+
  | 5. APP CODE & TRACERS                              |
  |    System.nanoTime(), clock_gettime(), perf/eBPF   |
  |    Trap: wrong clock ID or mismatched trace clock  |
  +-------------------------+--------------------------+
                            | read (no syscall!)
  +-------------------------v--------------------------+
  | 4. vvar + vDSO (read-only mapped ELF + data page)  |
  |    lockless seqcount + rdtsc + (delta*mult)>>shift |
  |    Trap: non-TSC clocksource -> 500+ ns syscall    |
  +-------------------------+--------------------------+
                            | updated on tick / adjtimex
  +-------------------------v--------------------------+
  | 3. KERNEL TIMEKEEPER (tk_core)                     |
  |    cycle_last, mult, shift, base ns, clock IDs     |
  |    Trap: suspend, leap second, watchdog demotion   |
  +-------------------------+--------------------------+
                            ^ adjtimex() nudges mult
  +-------------------------+--------------------------+
  | 2. SYNC DAEMON: chrony (NTP) / ptp4l+phc2sys (PTP) |
  |    disciplines frequency (slew) or jumps (step)    |
  |    Trap: WAN path asymmetry, mixed leap smearing   |
  +-------------------------+--------------------------+
                            | counts ticks
  +-------------------------v--------------------------+
  | 1. HARDWARE COUNTER                                |
  |    x86 TSC | ARM64 CNTVCT_EL0 | NIC PHC | HPET     |
  |    Trap: unstable TSC, VM exit trap, slow MMIO     |
  +----------------------------------------------------+
```

At the bottom, a silicon counter ticks. The kernel scales raw ticks into nanoseconds using an integer multiply-and-shift, maps that metadata read-only into every process via the virtual Dynamic Shared Object (vDSO), and lets a sync daemon continuously nudge the multiplier to match the outside world.

---

## 3. How It Actually Works

### 3.1 Hardware Clocksources, Invariant TSC & Watchdog Traps

Linux ranks available hardware counters and picks one active **clocksource**:

| Clocksource | Location | Read Cost | Verdict |
| :--- | :--- | :--- | :--- |
| `tsc` | In-core x86-64 | ~20–30 cyc | Wins: register read |
| `arch_sys_counter` | ARM64 `CNTVCT_EL0` | ~20–40 cyc | Graviton default |
| `kvm-clock` | Paravirt page | ~30–60 cyc | Guest VM corrected |
| `hpet` | Chipset MMIO | ~0.5–1 µs | Uncached bus read |
| `acpi_pm` | Chipset PM timer | ~1 µs+ | 24-bit (~4.6 s wrap) |

Everything outside the core pays a ~10–25× Memory-Mapped I/O (MMIO) tax. Modern servers rely on the 64-bit **Time Stamp Counter (TSC)** (`rdtsc`/`rdtscp` on x86-64) or `CNTVCT_EL0` on ARM64. Three `/proc/cpuinfo` flags make TSC trustworthy:

- `constant_tsc`: ticks at a fixed nominal rate regardless of turbo boost or idle frequency scaling.
- `nonstop_tsc`: keeps ticking through deep CPU sleep C-states. Together, `constant_tsc + nonstop_tsc` form **Invariant TSC**.
- `tsc_reliable`: synchronized across cores and sockets so cross-core deltas never go negative.

Because Invariant TSC measures fixed *time* rather than variable core cycles, never use it for Instructions Per Cycle (IPC); use the Performance Monitoring Unit (PMU) `cpu-cycles` counter via `perf stat`.

Three ways direct `rdtsc` bites low-latency code:
- **Out-of-order execution:** Bare `rdtsc` is non-serializing—the CPU can hoist `t1` inside the work you meant to bracket (`rdtsc; work(); rdtsc` executes `t1` before `work()` finishes). Use `lfence; rdtsc`, `rdtscp` (waits for prior instructions to retire and returns the CPU/NUMA ID from `IA32_TSC_AUX` in `ECX`), or `lfence; rdtscp; lfence`, and subtract empty-loop overhead.
- **Core migration:** If a thread migrates mid-measurement on a poorly synced multi-socket box, two counters get subtracted. Pin threads ([Chapter 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)) or discard samples where `rdtscp`'s CPU ID changed.
- **VM traps & watchdog demotion:** Hypervisors can scale or trap `rdtsc` into a microsecond VM exit—always measure new cloud instance types. Worse, Linux's **clocksource watchdog** cross-checks TSC against HPET/`acpi_pm`. If skew triggers `Clocksource tsc unstable`, the kernel demotes the box to HPET at runtime—making every `clock_gettime()` ~25× slower across all processes simultaneously. On known-good hardware, operators set `clocksource=tsc`, `tsc=reliable`, `tsc=nowatchdog`, or `clocksource.verify_n_cpus=` to limit per-CPU verification noise.

### 3.2 Kernel Clock IDs, Language APIs & Time Namespaces

One hardware counter backs multiple kernel views passed to `clock_gettime()`:

| Clock ID | NTP Adj. | Suspend | Best Use |
| :--- | :--- | :--- | :--- |
| `CLOCK_REALTIME` | Slew + step | Counted | Logs, DBs, TLS |
| `CLOCK_MONOTONIC` | Slew only | Paused | Durations, timeouts |
| `CLOCK_BOOTTIME` | Slew only | Counted | Leases across sleep |
| `CLOCK_MONOTONIC_RAW` | None | Paused | Crystal drift tests |
| `CLOCK_TAI` | Leap-free | Counted | PTP, ordered events |
| `*_COARSE` | Tick-cached | Matches | ~2–5 ns, 1–4 ms res |

- **Rule zero:** Durations, retries, rate limiters, benchmarks, and span lengths *always* use `CLOCK_MONOTONIC` (never jumps backward). Human-readable timestamps and cross-host wall time use `CLOCK_REALTIME`.
- **Coarse & CPU-time clocks:** `CLOCK_MONOTONIC_COARSE` reads the value last written by the timer tick (1 ms at `CONFIG_HZ=1000`, 4 ms at `CONFIG_HZ=250`) in ~2–5 ns with zero hardware reads. `CLOCK_THREAD_CPUTIME_ID` measures on-CPU execution time but always pays a full syscall (~250–600 ns).
- **International Atomic Time (`CLOCK_TAI`):** Wall time without leap seconds, currently **37 seconds ahead** of Coordinated Universal Time (UTC). The sync daemon must program the kernel's TAI−UTC offset, or `CLOCK_TAI` silently mirrors `CLOCK_REALTIME`.
- **Time namespaces (Linux 5.6+):** Containers restored via Checkpoint/Restore In Userspace (CRIU) shift `CLOCK_MONOTONIC` and `CLOCK_BOOTTIME` via `/proc/self/timens_offsets`. A host eBPF trace and an in-container app trace then sit on offset monotonic axes.

Language wrappers hide the clock ID, which is where timing bugs breed:

| Language API | Underlying Clock | Duration-Safe? |
| :--- | :--- | :--- |
| Java `System.nanoTime()` | `CLOCK_MONOTONIC` | Yes |
| Java `currentTimeMillis()` | `CLOCK_REALTIME` | **No** |
| Java `Instant.now()` | `CLOCK_REALTIME` | **No** |
| Go `time.Now()` (`Sub`) | Wall + Monotonic | Yes |
| C++ `steady_clock::now()` | `CLOCK_MONOTONIC` | Yes |

### 3.3 vDSO Seqlock & Worked TSC-to-Nanoseconds Math

With Spectre/Meltdown Kernel Page Table Isolation (KPTI), a full `syscall`/`sysret` round trip costs ~250–600 ns ([Chapter 06](../02-kernel-and-concurrency/06-syscalls-interrupts-and-context-switches.md)). To avoid burning cores on timestamps, Linux maps a read-only ELF library (`[vdso]`, exporting `__vdso_clock_gettime` on x86-64 and `__kernel_clock_gettime` on ARM64) plus a kernel-updated `vvar` data page into every process:

```text
  USER SPACE (no syscall)       vvar PAGE (kernel writes)
  1. s1 = READ(vd->seq)  <--->  seq (odd = writer active)
     if odd, spin               clock_mode (tsc vs hpet)
  2. now = rdtsc()              cycle_last, mask
  3. d = (now - cycle_last)&m   mult, shift
  4. ns = (d * mult) >> shift   base_sec, base_nsec
  5. s2 = READ(vd->seq)
     if s1 != s2, retry from 1
```

Readers never write to the `seqcount` (seqlock), so a hundred cores calling `clock_gettime()` cause zero cache-line bouncing—the same zero-write reader pattern as Read-Copy-Update (RCU) in [Chapter 09](../02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md).

| Call Path | Mechanism | Typical Cost |
| :--- | :--- | :--- |
| `CLOCK_MONOTONIC_COARSE` | vDSO cached tick | ~2–5 ns |
| `CLOCK_MONOTONIC` (TSC) | vDSO + `rdtsc` + shift | ~20–25 ns |
| `CLOCK_THREAD_CPUTIME_ID` | Always a syscall | ~250–600 ns |
| `CLOCK_MONOTONIC` (HPET) | Syscall + MMIO read | ~500 ns–1 µs |

You silently lose the vDSO fast path if (1) the clocksource falls back to HPET, (2) you request `*_CPUTIME_ID`, (3) a seccomp/audit policy traps the fallback, or (4) an `LD_PRELOAD` wrapper intercepts `clock_gettime`.

**Worked micro-example — why `(delta × mult) >> shift` beats division:**
Suppose a 2.4 GHz TSC brackets work: `t0 = 1,000,000,000,000`, `t1 = 1,000,000,072,000`, giving `delta = 72,000` ticks. Exact floating-point math says `72,000 × (10^9 ÷ 2.4×10^9) = 30,000 ns` (30 µs). Floating-point division is slow and forbidden inside kernel/interrupt paths without saving FPU state, so Linux precomputes a fixed-point reciprocal with `shift = 24` (`2^24 = 16,777,216`):

```text
  mult  = round( 16,777,216 / 2.4 ) = 6,990,507
  prod  = 72,000 * 6,990,507        = 503,316,504,000
  ns    = prod >> 24                = 30,000 ns
          (remainder 24,000 / 2^24  ~ 0.0014 ns truncated)

  Rounding error in mult:
    0.3333 / 6,990,506.667 ~ 47.7 ppb (parts per billion)
    47.7e-9 * 86,400 s/day ~ 4.12 ms/day drift!
```

Two mechanisms erase that 4.12 ms/day rounding drift: Linux picks the largest overflow-safe `shift` (e.g., `shift = 32` shrinks rounding error 256×), and the sync daemon calls `adjtimex()` to continuously nudge `mult`, absorbing rounding, crystal error, and thermal drift in one knob.

In ultra-hot paths (Chronicle Queue, LMAX Disruptor), store raw `uint64_t` TSC ticks in the ring buffer and convert to nanoseconds offline using the calibrated frequency from CPUID leaf `0x15` (`dmesg | grep -i 'tsc:'`).

### 3.4 Clock Sync (NTP, `chrony`, PTP) & Leap Seconds

Quartz crystals drift **10–50 ppm** (1–4 seconds/day). NTP exchanges four timestamps to estimate round-trip delay and offset:

```text
  Client                               Server
   t1=100.000000 ---- request ----> t2=100.020150
                                    (holds 50 us)
   t4=100.040100 <---- reply ------ t3=100.020200

  delay  = (t4 - t1) - (t3 - t2) = 40.05 ms RTT
  offset = ((t2 - t1) + (t3 - t4)) / 2
         = (0.020150 + (-0.019900)) / 2 = +125 us
```

The hidden ceiling is **path asymmetry**: `offset_error = (d_fwd − d_rev) ÷ 2`. An outbound path of 21.0 ms and return of 19.05 ms injects ~0.975 ms of irreducible bias that averaging can never remove.

- **`chrony` vs `ntpd`:** Modern Linux fleets standardize on `chrony` (faster convergence, intermittent-link resilience, NIC hardware timestamping, and strict slew control so clocks step only at boot and bend frequency smoothly thereafter). Meta's public NTP migration cut error from −10/+3 ms (`ntpd`) to ±200 µs (`chrony`) and ±100 µs (down to 11 ns per sample) with NIC hardware timestamping:

```text
  # /etc/chrony/chrony.conf (slew after boot, never jump)
  makestep 1.0 3          # step only >1s on first 3 syncs
  maxslewrate 83333.333   # cap frequency slew in ppm
  hwtimestamp *           # enable NIC hardware timestamps
  rtcsync                 # keep hardware RTC synced
```
- **Precision Time Protocol (PTP / IEEE 1588):** Achieves **sub-microsecond to tens-of-nanoseconds** datacenter sync by eliminating software queuing and WAN asymmetry:

```text
  GNSS 1 PPS --(ts2phc)--> Grandmaster NIC PHC
                                | (ptp4l over LAN)
                         Boundary Clock Switch
                                | (HW timestamps)
                         Server NIC PHC (/dev/ptp0)
                                | (phc2sys)
                     CLOCK_REALTIME / CLOCK_TAI
```

Under `linuxptp`, `ts2phc` feeds a Global Navigation Satellite System (GNSS) 1 PPS signal into the grandmaster Physical Hardware Clock (PHC), `ptp4l` syncs server NIC PHCs, `phc2sys` copies PHC time to kernel clocks, and `pmc` queries state. Inside KVM guests, `ptp_kvm` exposes host time as `/dev/ptp_kvm` with zero network asymmetry.

- **Socket timestamps (`SO_TIMESTAMPING`):** Request `SOF_TIMESTAMPING_TX_SCHED`, `TX_SOFTWARE`, `TX_HARDWARE`, and `RX_HARDWARE` (with `OPT_ID` + `OPT_TSONLY`). Subtracting `TX_SCHED` from `TX_SOFTWARE` isolates *in-host queuing delay* directly from kernel metadata.
- **Leap seconds & the 2035 abolition target:** Since 1972, 27 leap seconds have kept UTC within 0.9 s of Earth's rotation (last: Dec 31, 2016; TAI − UTC = 37 s). Because POSIX `time_t` cannot represent `23:59:60`, repeating a second steps `CLOCK_REALTIME` backward (causing the infamous 2012 Linux timer livelock).

```text
  offset vs UTC
  +1s |           +------- step (repeats 23:59:59!)
    0 +-----------+------------------------------> time

  +1s |       ________
      |   ___/        \___  smear (~11.6 ppm slow
    0 +--/                \-----> over 24h; no jump)
```

Cloud providers **smear** leap seconds—stretching 1 s over 24 h (~11.6 ppm slow on Google/AWS NTP) or ~18 h (Meta). Never mix smeared NTP with un-smeared PHC/UTC sources (AWS NTP smears; AWS Nitro PHC does not!). International standards bodies (CGPM/ITU) have targeted abolishing leap seconds by **~2035** (though a rare *negative* leap second remains possible before then if Earth rotation accelerates). Until then: enforce one fleet leap policy, use `CLOCK_MONOTONIC` for durations, and `CLOCK_TAI` for strict ordering.

### 3.5 The Tracing Toolbox, Off-CPU Flame Graphs & OS Noise

Modern Linux (6.12 / 6.18 / 7.3 LTS, 7.4 mainline) combines three core tracers plus continuous eBPF profilers (Parca, Pyroscope — [Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)):

| Tool | Mechanism | Aggregation | Best For |
| :--- | :--- | :--- | :--- |
| `perf` | PMU + tracepoints | Dump & post-proc | CPU, `perf c2c` |
| `ftrace` | tracefs hooks | In-kernel ring | `function_graph` |
| eBPF/`bpftrace` | Probes + maps | In-kernel histo | Tail latency dists |

Lock every tracer onto **`CLOCK_MONOTONIC`**: `perf record -k CLOCK_MONOTONIC`, `bpf_ktime_get_ns()` (or `_boot_ns` / `_tai_ns`), and `mono` for `ftrace` (built into `/sys/kernel/tracing` on every locked-down host):

```bash
cd /sys/kernel/tracing
echo mono > trace_clock
echo function_graph > current_tracer
echo vfs_read > set_graph_function
echo 1 > tracing_on; sleep 1; echo 0 > tracing_on
```

Pair with `-XX:+PreserveFramePointer` on JVMs so `--call-graph fp` captures Java frames (`dwarf` is heavy; `lbr` is depth-limited). Use `perf c2c record -a` to catch cache-line false sharing ([Chapter 02](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)).

**The on-CPU blind spot:** CPU sampling only sees *running* threads. In a typical backend request:

```text
  Request wall time: 40 ms
  |- On-CPU:   2 ms  ##  <-- all perf CPU flamegraph sees
  +- Off-CPU: 38 ms  ###################################
                     (futex, Redis/DB socket, GC, runq)
```

`offcputime` (eBPF hook on `finish_task_switch()`), `offwaketime` (joins blocked stack + waker stack), and `runqlat` expose that missing 38 ms. At ~102k context switches/sec, Brendan Gregg measured `perf` event dumping at ~9% throughput cost and 224 MB/10 s versus ~6% for in-kernel eBPF histograms—keep captures bounded (e.g., 30 s) during incidents and pass `--state 2` (blocking states) to strip preemption noise. For Java, `async-profiler` (wall-clock mode) and Java Flight Recorder (JFR) avoid safepoint bias cleanly.

**Measuring OS noise:** When the app is innocent, `rtla osnoise` loops with interrupts enabled and attributes gaps to `NMI`, `IRQ`, `SIRQ`, `THREAD`, and `HW` (unobservable firmware System Management Interrupts (SMIs) on bare metal, or hypervisor steal in VMs). `rtla timerlat` and `cyclictest` measure timer-to-wakeup deadline jitter. On dedicated cores, `nohz_full`, `rcu_nocbs`, and `isolcpus` suppress scheduling ticks—keeping at least one housekeeping CPU, remembering a ~1 Hz residual tick remains, and avoiding POSIX CPU timers that defeat adaptive ticks ([Chapter 20](../06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md)).

---

## 4. In Production & Live Inspection

**Cloud uncertainty bounds & compliance:** AWS Nitro exposes a hardware PHC to EC2 instances (<40 µs error bound vs <100 µs NTP) plus `phc_error_bound` in sysfs. Its `ClockBound` daemon computes `system_time + (0.5 × root_delay) + root_dispersion + phc_error_bound` and returns an `(earliest, latest)` interval—the same uncertainty-window primitive Google Spanner's TrueTime uses to order global transactions. In finance, MiFID II RTS 25 mandates ≤100 µs UTC divergence and 1 µs granularity for high-frequency trading, making GNSS + PTP an audited requirement ([Chapter 19](../06-low-latency-labs-and-drills/19-hft-networking-wire-to-trade.md)).

**Distributed clock traps:** Kafka's default `CreateTime` trusts the *producer's* `CLOCK_REALTIME` (one skewed producer poisons `offsetsForTimes()` and retention; switch to `LogAppendTime` or explicit sequences). Cassandra/DynamoDB Last-Write-Wins (LWW) drops writes silently under skew. And green-thread runtimes (Go goroutines, Tokio tasks, Java virtual threads) multiplex onto OS carrier threads, hiding logical waits from kernel `offcputime`—use `runtime/trace`, Tokio Console, or JFR virtual-thread events.

**End-to-end p99.9 triage walkthrough:** A Kubernetes Spring Boot service (Kafka → Redis → Postgres) shows p50 = 1.8 ms, p99 = 6 ms, **p99.9 = 180 ms** at 35% average CPU. Run this six-step funnel on one timeline:

```bash
# Step 0: Verify clocksource, vDSO, sync & PTP/PHC
cat /sys/devices/system/clocksource/clocksource0/\
current_clocksource
dmesg | grep -iE 'clocksource|tsc unstable'
chronyc tracking | grep -E 'System|RMS|Root'
ethtool -T eth0 | grep -E 'hardware-|PTP'
pmc -u -b 0 'GET CURRENT_DATA_SET'   # PTP offset
phc_ctl /dev/ptp0 cmp                # PHC vs sys clock
# Quick vDSO check: 0 clock_gettime syscalls expected
strace -c -e trace=clock_gettime ./bench_clock
```

Clock is TSC, RMS offset is 3 µs, zero steps—so the 180 ms spike is real.

```bash
# Step 1: On-CPU vs Off-CPU on CLOCK_MONOTONIC
perf record -F 99 -a -g -k CLOCK_MONOTONIC -- sleep 30
offcputime-bpfcc -p "$PID" --state 2 -df 30 > off.stacks

# Step 2: Check hypervisor steal, OS noise & wakeups
vmstat 1 5
rtla osnoise top -d 15s
rtla timerlat top -a 30
cyclictest -m -S -p 95 -i 200 -h 400 -q -D 30

# Step 3: GC (JFR) vs scheduler runqueue latency
jcmd "$PID" JFR.start name=lat settings=profile \
  duration=60s filename=/tmp/lat.jfr
runqlat-bpfcc -m 30
```

CPU flame graph is flat, steal is 0%, `osnoise` shows 99.98% CPU available (9 µs max gap), and JFR GC peaks at 12 ms. Yet `runqlat` reveals a distinct tail waiting **64–127 ms** despite 35% box utilization:

```text
   msecs       : count   distribution
    0 -> 1     : 148213  |*************************|
    2 -> 3     :    902  |                         |
    4 -> 7     :     41  |                         |
   64 -> 127   :     19  |  <-- matches p99.9!     |
```

That bimodal gap points straight to Kubernetes cgroup CPU throttling:

```bash
# Step 4: Confirm cgroup v2 CPU quota throttling
cat /sys/fs/cgroup/kubepods.slice/.../cpu.max
# 40000 100000  (0.4 CPU per 100 ms period)
cat /sys/fs/cgroup/kubepods.slice/.../cpu.stat
# nr_periods 53211 | nr_throttled 4118 (7.7%!)

# Live futex latency histogram via bpftrace (nsecs=mono)
bpftrace -e 'tracepoint:syscalls:sys_enter_futex \
  /pid=='"$PID"'/{@t[tid]=nsecs;} \
  tracepoint:syscalls:sys_exit_futex /@t[tid]/ \
  {@us=hist((nsecs-@t[tid])/1000); delete(@t[tid]);}'
```

Multiple JVM threads (JIT, GC, Netty) burn the 40 ms quota in 20 ms and freeze for the rest of the 100 ms period; two back-to-back periods explain 180 ms exactly. **Step 5:** Set `-XX:ActiveProcessorCount` to match the quota (or raise/remove the CPU limit), then re-run `runqlat` and verify `nr_throttled` collapsed on the identical clock.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **`CLOCK_REALTIME` for durations:** `System.currentTimeMillis()` and `Instant.now()` break silently on NTP steps and leap seconds. Audit every timeout, retry, and SLO timer to use `CLOCK_MONOTONIC`.
- **Unfenced or unpinned `rdtsc`:** Measuring <200 ns blocks with bare `rdtsc` invites out-of-order skew; migrating across unsynchronized sockets gives negative deltas. Use `rdtscp` + core pinning, or stick to vDSO `CLOCK_MONOTONIC` (~20–25 ns).
- **Coordinated omission in load tests:** A closed-loop benchmark that waits for one response before sending the next pauses *during* a 180 ms server stall—logging one slow sample instead of hundreds of queued requests. Use open-loop arrival generators with HdrHistogram correction.
- **Observer effect (`strace` & heavy dumps):** `strace` stops the tracee twice per syscall via `ptrace`, adding 10–50× overhead and distorting lock timing. Prefer `perf trace` or in-kernel eBPF histograms, and never instrument every iteration of a sub-50 ns loop.
- **Missing frame pointers & hidden throttling:** Omitting `-XX:+PreserveFramePointer` produces truncated Java stacks; ignoring `cpu.stat` `nr_throttled` hides 100 ms stalls behind calm 1-minute CPU averages.
- **When *not* to over-optimize:** Don't deploy GNSS + PTP hardware when `chrony` LAN sync (~50 µs) satisfies your SLOs. Don't bypass vDSO with raw `rdtsc` unless sub-25 ns timing is truly on your hot path. And when millisecond timestamps suffice at millions/sec (e.g., log lines), `CLOCK_MONOTONIC_COARSE` (~3 ns) wins effortlessly.

---

## 6. 60-Second Cheat Sheet

- **One iron rule:** Use `CLOCK_MONOTONIC` (`System.nanoTime()`) for all durations, timeouts, and spans; use `CLOCK_REALTIME` only for human/cross-host display; use `CLOCK_TAI` for leap-free ordering.
- **Guard your clocksource:** Assert `current_clocksource` is `tsc` (or `arch_sys_counter` on ARM64) and alert on `Clocksource tsc unstable` in `dmesg`, which silently demotes every timestamp to a ~25× slower HPET syscall.
- **Know the vDSO math:** `clock_gettime()` dodges syscalls via a lockless `seqcount` on `vvar`, one `rdtsc`, and fixed-point `(delta × mult) >> shift`; `chrony`/`phc2sys` discipline drift solely by nudging `mult`.
- **WAN NTP ceiling:** Half of routing asymmetry (`(d_fwd − d_rev) ÷ 2`) is irreducible offset bias; sub-microsecond sync requires PTP (`ptp4l` + `phc2sys`) with NIC PHC timestamps and boundary clocks.
- **Leap seconds until ~2035:** Never mix smeared NTP with un-smeared PTP/UTC on one host or consistency domain; keep internal durations monotonic and orderings on `CLOCK_TAI`.
- **Align every tracer:** Put `perf -k CLOCK_MONOTONIC`, `ftrace` `trace_clock=mono`, `bpf_ktime_get_ns()`, and `System.nanoTime()` on one axis before debugging.
- **Trace off-CPU & OS noise first:** CPU flame graphs miss blocked time—pair `offcputime --state 2`, `runqlat`, `rtla osnoise`/`timerlat`, and cgroup `nr_throttled` to separate app work from kernel interference.

---

**Previous:** [17. Virtualization, MicroVMs & Confidential Compute](17-virtualization-microvms-and-confidential-compute.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [19. HFT Networking: Wire to Trade](../06-low-latency-labs-and-drills/19-hft-networking-wire-to-trade.md)
