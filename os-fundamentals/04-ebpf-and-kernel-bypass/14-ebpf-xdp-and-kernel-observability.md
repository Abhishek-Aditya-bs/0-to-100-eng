[← OS Fundamentals Index](../README.md) · Chapter 14 of 22 · Track: eBPF & Kernel Bypass

# 14. eBPF, XDP & Kernel Observability

> **You cannot ship an out-of-tree C kernel module to production without risking host panics, yet copying every packet or syscall to user space destroys throughput. eBPF turns the live Linux kernel into a verified, Just-In-Time (JIT) compiled sandbox — safely executing custom code at networking, tracing, and subsystem hooks with near-native speed.**

---

## 1. The Engineering Problem

Imagine a JVM microservice running at a steady 4 ms p99 latency, except twice an hour when p99 spikes to 900 ms. Your Spring controller reports 3 ms. Kafka consumer lag looks flat. Your Application Performance Monitoring (APM) agent only instruments Java bytecode, so it sees nothing.

The missing 897 ms happened *inside the kernel*:
- **Run-queue starvation:** a noisy container hogged CPU ([Chapter 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)).
- **TCP retransmit:** a top-of-rack switch dropped one frame, triggering a 200 ms+ retransmit timeout.
- **Memory stall:** a page fault hit swap or transparent huge-page compaction ([Chapter 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md)).
- **Cgroup I/O throttle:** a buffered `write()` blocked in the storage layer ([Chapter 10](../03-storage-and-networking/10-storage-page-cache-nvme-and-filesystems.md)).

Now flip to the datapath. A Distributed Denial-of-Service (DDoS) flood hits at 14.88 million packets per second (Mpps). By the time `iptables` sees a frame, Linux has already allocated and initialized an `sk_buff` (socket buffer — a multi-hundred-byte per-packet metadata struct) and walked netfilter hooks, burning ~1,500+ CPU cycles just to throw the packet away.

Every legacy option broke down in production:

| Legacy Approach | Why It Fails in Production |
| :--- | :--- |
| App logging / APM | Blind to scheduler, TCP, page faults, cgroups |
| `strace` / `ptrace` | Two context switches/syscall; 10–100× slowdown |
| Kernel module | One null pointer panics the host; rebuild/kernel |
| Upstream patch | ~1 year to merge; ~3 years to hit LTS distros |
| `perf` CPU sample | Great on-CPU; blind to blocked off-CPU waits |

Both observability and line-rate filtering are the same problem: **run custom code inside a live kernel at low cost without the ability to crash it.** Standardized as an IETF Standards Track Instruction Set Architecture (ISA) in **RFC 9669**, eBPF is now a proper noun rather than an acronym; its 1992 ancestor survives as classic BPF (`cBPF`) in `seccomp` filters and `tcpdump`.

---

## 2. The Mental Model in One Picture

Think of eBPF as the JVM safety model applied to the Linux kernel: portable bytecode, a static verifier instead of a runtime crash, a native JIT compiler, and a restricted kernel API.

```text
  USER SPACE (build + load)      LINUX KERNEL
  +-----------------------+      +----------------------+
  | prog.bpf.c            |      | VERIFIER             |
  +-----------+-----------+      | proves termination,  |
              | clang -target    | bounds, no ptr leaks |
              v bpf              +----------+-----------+
  +-----------------------+                 | accepted
  | prog.bpf.o (ELF)      | bpf(PROG_LOAD)  v
  |  .text  (bytecode)    +---------> +-----------+
  |  .maps  (map specs)   |           | NATIVE JIT|
  |  .BTF + CO-RE relocs  |           +-----+-----+
  +-----------+-----------+                 | x86/ARM64
              v                             v
  +-----------------------+ attach  +-------------------+
  | libbpf / cilium-ebpf  +-------->| HOOK POINT        |
  | (loader + consumer)   |         | XDP/tcx/netkit/   |
  +-----------+-----------+         | fentry/tp/LSM     |
              |                     +---------+---------+
              |  read / poll                  | runs on
              |       +-------------+         | event
              +------>|  BPF MAPS   |<--------+
                      | (shared mem)| lookup/update/push
                      +-------------+
```

Compiled bytecode lives inside an Executable and Linkable Format (ELF) object alongside **BPF Type Format (BTF)** metadata — compact struct layouts (~5 MB in `/sys/kernel/btf/vmlinux` vs hundreds of MB for DWARF debug symbols). Once verified and JIT-compiled into x86-64 or ARM64 machine code, programs run directly at kernel hooks and exchange all persistent state through **Maps**.

---

## 3. How It Actually Works

### 3.1 The eBPF VM, Verifier & Maps

The RFC 9669 virtual machine maps nearly 1:1 onto x86-64 and ARM64 (AWS Graviton) hardware so JIT codegen is fast and tight:
- **11 × 64-bit registers:** `r0` (helper return / program verdict), `r1`–`r5` (arguments; `r1` on entry is the hook context pointer, capping helpers at 5 args), `r6`–`r9` (callee-saved), and `r10` (read-only frame pointer into the stack).
- **Hard bounds:** 8-byte instructions (16 B wide), **512-byte stack per frame**, up to **16 call frames** and **256 subprograms**. Making `r10` read-only prevents stack smashing and keeps safety proofs tractable.
- **Doorways out:** Programs cannot sleep (in most hooks), use floating point, or dereference arbitrary kernel/user pointers. They invoke either frozen, UAPI-stable **helpers** (`bpf_map_lookup_elem`, `bpf_ktime_get_ns`, `bpf_redirect`) or modern **kfuncs** (ordinary kernel functions exported to BPF — powerful, but unstable across kernel upgrades). Newer primitives add **`dynptr`** (bounds-checked dynamic slices over packets/rings) and **BPF arena** (sparse shared heap pages accessible from both BPF and user space).

**The Verifier** is a static proof checker, not a linter. It explores reachable control-flow paths, tracking every register's type (`NOT_INIT`, `SCALAR_VALUE`, `PTR_TO_CTX`, `PTR_TO_MAP_VALUE`, `PTR_TO_PACKET`, `PTR_TO_BTF_ID`) alongside a tracked number (`tnum` known/unknown bitmask) and signed/unsigned min/max bounds:

```text
  r2 = *(u32 *)(r1 + 0)     # SCALAR, umin=0, umax=4G-1
  if r2 > 63 goto out       # taken: r2 >= 64
                            # fallthru: umin=0, umax=63
  r3 = r6 + r2              # PTR_TO_MAP_VALUE, off [0,63]
  *(u8 *)(r3 + 0) = 1       # 64B map value -> ACCEPTED
```

Delete the `if` and the verifier rejects with `invalid access to map value`. To bound verification cost, the verifier uses **state pruning** (skipping already-proven states) under a **1,000,000 explored-instruction ceiling**. It also inserts Spectre `nospec` barriers and pointer-masking sanitizers against speculative out-of-bounds reads.

Loops evolved in three steps: bounded unrolled loops (5.3) → **`bpf_loop()`** (5.17, up to 1M iterations; callback verified *once* instead of unrolled, slashing complexity ~100×) → **open-coded iterators** and `may_goto` escape hatches (6.9+). Every pointer arithmetic step on a packet invalidates prior bounds proofs — you must re-verify against `data_end` after each offset adjustment.

**Maps** are kernel-resident key/value stores ("Redis inside the kernel") addressed by file descriptor:

| Map Type | Layout / Property | Primary Use |
| :--- | :--- | :--- |
| `ARRAY` / `HASH` | Fixed / keyed KV | Config, per-PID or flow state |
| `PERCPU_*` | 1 slot per CPU core | Lock-free high-rate counters |
| `LRU_HASH` | Bounded eviction | Edge flow tables, NAT state |
| `LPM_TRIE` | Longest-prefix match | IP routing tables, blocklists |
| `RINGBUF` | Shared MPSC queue | Ordered event streaming |
| `PROG_ARRAY` | Index → BPF program | Tail-call dispatch chains |
| `DEVMAP`/`CPUMAP` | Index → NIC / CPU | `XDP_REDIRECT` targets |
| `SOCKMAP`/`ARENA` | Sockets / sparse mem | Socket splice / shared heap |

*(Modern Linux 7.2+ also adds resizable hash maps so tables need not pre-allocate worst-case capacity up front.)*

**Why Per-CPU Maps Are Mandatory for Counters:** Incrementing a shared `HASH` counter from 16 cores causes atomic cache-line bouncing ([Chapter 02](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)). A `PERCPU_ARRAY` gives each CPU its own cache line for plain non-atomic `+= 1`; user space sums all slices on scrape. Watch the memory bill: 1,000,000 × 8 B entries on a 64-core host = `512 MB` charged to the creating cgroup.

**`BPF_MAP_TYPE_RINGBUF` vs Legacy `PERF_EVENT_ARRAY`:** Legacy perf buffers used one ring per CPU, causing cross-CPU event reordering and single-core bursts overflowing while other cores sat empty. `RINGBUF` provides one shared Multi-Producer Single-Consumer (MPSC) ring with global ordering and a zero-copy `bpf_ringbuf_reserve()` → fill → `bpf_ringbuf_submit()` protocol.

Size it honestly. A 56-byte event plus 8-byte header takes 64 bytes. In a 256 KiB ring at 50,000 events/s:

```text
  capacity = 262,144 B / 64 B = 4,096 records
  headroom = 4,096 / 50,000   = 0.0819 s (~82 ms)
```

82 ms is shorter than a JVM Garbage Collection (GC) pause or slow disk flush. Size rings for worst-case consumer stalls and export the reserve-failure drop counter. To make maps or programs survive an agent restart, **pin** them to `/sys/fs/bpf` (`bpffs`).

---

### 3.2 Networking Hooks (`XDP`, `tcx`, `netkit`) & the 67 ns Budget

**eXpress Data Path (XDP)** runs inside the Network Interface Card (NIC) driver's New API (NAPI) poll loop on the raw Direct Memory Access (DMA) page — **before Linux allocates an `sk_buff`** ([Chapter 11](../03-storage-and-networking/11-network-rx-tx-path-napi-and-steering.md)).

```text
  Wire -> NIC (RSS flow hash + DMA frame into page)
            |
            v  IRQ -> NAPI poll loop (softirq)
  +--------------------------------------------------+
  | XDP Program  (raw bytes: data..data_end, no skb) |
  +---+-----+---------+------------+----------+------+
      |     |         |            |          |
   DROP    TX      ABORTED     REDIRECT     PASS
  (~99ns) (same  (drop+trace   (DEVMAP /      |
           NIC)    bug event)   CPUMAP /      v
                                AF_XDP)  alloc sk_buff
                                              |
                                              v
                                     +----------------+
                                     |  tcx ingress   |
                                     +--------+-------+
                                              v
                                   netfilter -> socket
```

Always benchmark in native driver mode (`xdpdrv`); `xdpgeneric` runs *after* `sk_buff` allocation for unsupported virtual NICs, and hardware `xdpoffload` is rarely shipped. XDP provides 256 bytes of headroom (`bpf_xdp_adjust_head`) for encapsulation headers, and enforces strict verifier bounds checks on every header plus network byte-order conversion (`bpf_htons`):

```c
struct ethhdr *eth = data;
if ((void *)(eth + 1) > data_end) return XDP_PASS;
if (eth->h_proto != bpf_htons(ETH_P_IP)) return XDP_PASS;
struct iphdr *ip = (void *)(eth + 1);
if ((void *)(ip + 1) > data_end) return XDP_PASS;
struct udphdr *udp = (void *)ip + ip->ihl * 4;
if ((void *)(udp + 1) > data_end) return XDP_PASS;
if (udp->dest == bpf_htons(53)) return XDP_DROP;
```

**Worked 67 ns Budget (10 GbE Line Rate):** A minimum 64-byte Ethernet frame consumes 7 B preamble + 1 B Start-of-Frame Delimiter (SFD) + 12 B Inter-Frame Gap (IFG) on the wire:

```text
  wire_bytes = 64 + 7 + 1 + 12 = 84 B = 672 bits
  max_rate   = 10e9 / 672      = 14,880,952 (~14.88 Mpps)
  budget     = 1 / 14.88e6     = 67.2 ns/pkt
  cycles     = 67.2 ns * 3 GHz = ~201 cycles (2-3 misses)
```

Compare Cloudflare's single-core drop measurements (ratios hold across CPU generations):

| Drop Layer | Hook Position | Mpps (1 core) | ns / pkt |
| :--- | :--- | :--- | :--- |
| `recvmmsg` loop | User space | 0.175 | 5,714 |
| `iptables` INPUT | Netfilter filter | 0.608 | 1,645 |
| `iptables` raw | Pre-conntrack | 1.688 | 592 |
| `tc` ingress | Post-`sk_buff` | 1.80 | 556 |
| **`XDP_DROP`** | **NIC driver** | **10.1** | **99** |

Moving the drop from raw `iptables` to XDP saves `592 - 99 = 493 ns` (~1,480 cycles of skipped `sk_buff` allocation and hook traversal). At 10 GbE (14.88 Mpps), absorbing a flood takes `ceil(14.88 / 10.1) = 2 cores` with XDP vs `9 cores` with `iptables`. At 100 GbE (148.8 Mpps), it is **15 cores vs 89 cores** — netfilter stops scaling altogether.

**`tcx` and `netkit`:** When you need **egress**, socket/cgroup metadata, NAT, or conntrack state, attach after `sk_buff` creation using **`tcx` (Traffic Control Extension)**. Unlike legacy qdisc `tc` boilerplate (where agents silently overwrote each other), `tcx` uses native BPF links with explicit ordering (`BPF_F_BEFORE`/`BPF_F_AFTER`) and automatic detach on fd close.

For container networking, **`netkit`** replaces legacy `veth` pairs by running BPF directly inside the network-namespace device's transmit routine — eliminating the intermediate queue and softirq scheduling hop, while unlocking active RX/TX queue leasing, `io_uring`, and BIG TCP optimizations:

```text
  veth:   pod -> veth0 -[queue]-> veth1 -> host softirq
                          ^ extra queue + sched hop

  netkit: pod -> netkit [BPF inline in xmit] -> peer/host
                          ^ zero queue, direct verdict
```

---

### 3.3 Observability Hooks & `bpftrace` Recipes

Choose the most stable, lowest-overhead tracing hook available:

| Hook | Mechanism | Stability & Cost |
| :--- | :--- | :--- |
| `tracepoint` | Static kernel NOP | Stable ABI; ~0 cost when off |
| `fentry`/`fexit` | BTF direct trampoline | Fast, typed; `fexit` sees args+ret |
| `kprobe`/`kretprobe` | Breakpoint / jump | Breaks on rename; `maxactive` misses |
| `USDT` | App ELF NOP notes | Stable (`libjvm`, Postgres, glibc) |
| `uprobe`/`uretprobe` | Userspace trap | **Expensive** (kernel trap per call) |

**Pick order:** `tracepoint` → `fentry`/`fexit` (with `tracing_multi` / `kprobe.multi` for bulk glob attachment) → `kprobe` → `USDT` → `uprobe` (cold paths only, or OpenSSL `SSL_write`/`SSL_read` plaintext capture without TLS keys). For JVM apps, keep Java Flight Recorder (JFR) / `async-profiler` for bytecode frames and use eBPF for kernel stalls correlated by Thread ID ([Chapter 18](../05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md)).

**`bpftrace` one-liners** aggregate histograms *in the kernel*, shipping summaries instead of millions of raw events:

```bash
# 1. VFS read latency histogram (ns) via fentry/fexit
bpftrace -e '
  fentry:vfs_read { @t[tid] = nsecs; }
  fexit:vfs_read /@t[tid]/ {
    @ns = hist(nsecs - @t[tid]); delete(@t[tid]); }'

# 2. Run-queue wait latency (us): noisy-neighbor proof
bpftrace -e '
  tracepoint:sched:sched_wakeup { @w[args.pid] = nsecs; }
  tracepoint:sched:sched_switch /@w[args.next_pid]/ {
    @rq_us = hist((nsecs - @w[args.next_pid]) / 1000);
    delete(@w[args.next_pid]); }'

# 3. Off-CPU blocked time (us) by kernel stack
bpftrace -e '
  tracepoint:sched:sched_switch { @o[tid] = nsecs; }
  tracepoint:sched:sched_wakeup /@o[args.pid]/ {
    @blk_us[kstack] = sum((nsecs - @o[args.pid]) / 1000);
    delete(@o[args.pid]); }'

# 4. TCP retransmits by process + disk I/O size dist
bpftrace -e 'kprobe:tcp_retransmit_skb
             { @[comm] = count(); }'
bpftrace -e 'tracepoint:block:block_rq_issue
             { @bytes = hist(args.bytes); }'
```

When sampling CPU flame graphs (`profile:hz:99`), use **99 Hz** — never 100 Hz — to avoid lockstep phase bias with 10 ms OS timers.

---

### 3.4 `libbpf`, CO-RE & `struct_ops`

Kernel struct offsets (`task_struct->real_parent->tgid`) shift across kernel versions. Legacy BPF Compiler Collection (BCC) solved this by shipping ~100 MB of Clang/LLVM plus kernel headers onto every production host to recompile at startup.

**Compile Once – Run Everywhere (CO-RE)** eliminates runtime compilation:

```text
  BUILD BOX:
    bpftool btf dump file /sys/kernel/btf/vmlinux \
      format c > vmlinux.h
    clang -O2 -g -target bpf -c prog.bpf.c -o prog.bpf.o
    bpftool gen skeleton prog.bpf.o > prog.skel.h
      -> BPF_CORE_READ() emits field-name relocations
         (-g is mandatory to emit BTF + CO-RE records)

  PRODUCTION HOST (different kernel):
    libbpf open() -> reads /sys/kernel/btf/vmlinux
                  -> patches offsets + checks field_exists
    libbpf load() -> bpf() syscall -> verifier -> JIT
    libbpf attach() -> wires hooks via BPF links
```

The generated skeleton embeds the bytecode into a single static C, Rust (`libbpf-rs`), or pure-Go (`cilium/ebpf`) binary. The `open()` step lets you set read-only `.rodata` globals (which the verifier constant-folds) and resize maps before `load()`.

**`struct_ops` — eBPF as a Pluggable Kernel ABI:** Beyond passive hooks, `struct_ops` maps let BPF programs implement kernel function-pointer vtables directly:

| Subsystem | Kernel Capability in BPF |
| :--- | :--- |
| TCP Congestion | Custom CUBIC/BBR algorithms hot-loaded |
| **`sched_ext`** | Pluggable CPU schedulers (`scx_lavd` on SteamOS) |
| BPF qdisc | Custom traffic-control queueing disciplines |
| **`io_uring`** | BPF-driven in-kernel completion/event loops |

If a `sched_ext` scheduler stalls, the kernel auto-ejects it back to the default scheduler ([Chapter 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)); `io_uring` `struct_ops` pairs with async submission rings ([Chapter 13](../03-storage-and-networking/13-io-uring-and-modern-async-io.md)).

---

## 4. In Production & Live Inspection

Modern cloud infrastructure runs on eBPF across networking, load balancing, profiling, and security:
- **Cilium (GKE Dataplane V2, Azure & EKS):** Replaces `kube-proxy`'s O(N) `iptables` chains (which stall on 5,000+ service updates) with O(1) BPF hash lookups at `cgroup/connect` and `tcx`, adds weighted Maglev load balancing, and adopts `netkit` container datapaths.
- **Meta Katran:** XDP Layer-4 load balancer using Maglev consistent hashing, Direct Server Return (DSR) via IP-in-IP (bypassing the balancer on large responses), QUIC connection IDs, and per-CPU LRU flow tables.
- **Cloudflare L4Drop:** Compiles DDoS signatures straight into XDP bytecode; absorbed **8+ Mpps on a single server** for ~10% extra host CPU, paired with `xdpcap` for packet capture.
- **Continuous Profiling & Security:** **Parca** and **Grafana Pyroscope** sample fleets continuously via `PERF_EVENT` eBPF hooks (<1% CPU overhead). **Pixie** captures TLS payloads via `SSL_write`/`SSL_read` uprobes. **Falco** and **Tetragon** enforce runtime security policies via CO-RE `fentry` and **BPF Linux Security Module (LSM)** hooks.

**Live Linux Inspection (`bpftool` + Overhead Accounting):**

```bash
# Inspect loaded programs, maps, links, net & BTF
bpftool prog list
bpftool prog dump xlated id 219   # post-verifier ops
bpftool prog dump jited id 219    # native machine code
bpftool prog load p.bpf.o /sys/fs/bpf/p -d  # debug log
bpftool map list                  # sizes + memlock
bpftool net show                  # XDP & tcx per NIC
bpftool link list                 # BPF links + pins
bpftool btf dump id 1 format c    # kernel BTF types

# Measure exact per-invocation runtime overhead (ns)
sysctl -w kernel.bpf_stats_enabled=1
bpftool prog show                 # run_time_ns / run_cnt
sysctl -w kernel.bpf_stats_enabled=0
```

Divide `run_time_ns / run_cnt` to verify your program's exact nanosecond cost before leaving it enabled in production.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

eBPF wins whenever you need **safety + portability + hot-loading + low overhead** simultaneously:

| Alternative | Where It Beats eBPF | Why eBPF Usually Wins |
| :--- | :--- | :--- |
| Kernel module | Unrestricted kernel API | Crash risk; per-kernel builds |
| DPDK bypass | Peak raw Mpps/core | Burns cores; drops OS stack |
| In-process APM | Domain/business context | Blind to kernel & scheduler |

Do not over-optimize with eBPF in two cases:
1. **Peak raw packet throughput on dedicated NICs:** Data Plane Development Kit (DPDK) polling dedicated cores still beats XDP at extreme line rates ([Chapter 15](15-kernel-bypass-dpdk-af-xdp-and-spdk.md)).
2. **Application domain semantics:** eBPF sees `write()` took 40 ms, never *which customer checkout* triggered it. Pair eBPF infrastructure telemetry with OpenTelemetry / JFR.

**Operational Gotchas & Triage:**

| Failure Symptom | Root Cause | Production Fix |
| :--- | :--- | :--- |
| `invalid mem access` | Pointer math voided proof | Re-check `data_end`; `barrier_var` |
| `BPF prog too large` | Unrolled loop hit 1M cap | Use `bpf_loop()` or tail calls |
| App p99 spikes | `uprobe` on hot function | Switch to USDT or sampling |
| Host / pod OOM | Pre-alloc map / leak | Cap `max_entries`; `LRU_HASH` |
| Hook vanishes | Owning fd closed | Pin BPF link in `/sys/fs/bpf` |
| `tcpdump` blind | XDP drops pre-tap | Use `xdpcap` or mirror path |
| `helper not allowed` | Missing GPL license | Add `SEC("license") = "GPL"` |

**Additional operational traps:**
- **Verifier vs compiler:** Clang `-O2` can spill pointers or reorder bounds checks across registers; use `barrier_var()` and test CO-RE binaries in CI against your exact production LTS kernels (6.12 / 6.18 / 7.3), not just latest mainline (7.4).
- **One XDP program per NIC:** If Cilium owns `eth0`, a second XDP attach returns `EBUSY` — chain via `libxdp`'s dispatcher or move to `tcx`. Declare multi-buffer support if your network uses jumbo frames (MTU > 1500).
- **Least-privilege loading:** Production kernels set `kernel.unprivileged_bpf_disabled=1`. Loading requires `CAP_BPF` + `CAP_PERFMON` (tracing) or `CAP_NET_ADMIN` (networking). Modern kernels reduce host-root exposure via **BPF tokens** (delegating scoped load rights into user namespaces) and **signed BPF programs** (6.18+ cryptographic verification).

---

## 6. 60-Second Cheat Sheet

- **Core model:** eBPF (IETF RFC 9669) runs verified, JIT-compiled bytecode at kernel hooks with 11 registers, a 512 B stack, and shared **Maps** as the only state channel.
- **Verifier rules:** Every path must prove termination (≤1M explored insns; use `bpf_loop()` to stop unrolling) and bounds safety (re-check packet pointers against `data_end` after every arithmetic step).
- **Per-CPU & Ringbuf:** Always use `PERCPU_ARRAY`/`PERCPU_HASH` for hot counters (no atomic cache-line bouncing), and `BPF_MAP_TYPE_RINGBUF` sized for worst-case consumer pauses (~82 ms for 256 KiB at 50k × 64 B events/s).
- **XDP vs `tcx` vs `netkit`:** XDP runs pre-`sk_buff` (~99 ns drop vs ~592 ns `iptables` within a 67.2 ns 10 GbE budget); `tcx` adds egress + connection metadata; `netkit` replaces `veth` to eliminate container queueing hops.
- **Tracing hierarchy:** Prefer `tracepoint` → `fentry`/`fexit` (BTF trampoline, args+ret together) → `kprobe` → `USDT`; avoid `uprobe` on hot paths. Use `bpftrace` for ad-hoc off-CPU and runq latency triage.
- **Portability & extensibility:** Ship static **CO-RE** binaries (`libbpf` + `/sys/kernel/btf/vmlinux`) — never Clang in prod. Use **`struct_ops`** when extending schedulers (`sched_ext`) or `io_uring`.
- **Measure, don't guess:** Audit loaded programs with `bpftool prog/map/net/link` and verify per-call nanosecond cost with `kernel.bpf_stats_enabled=1`.

---

**Previous:** [13. io_uring & Modern Async I/O](../03-storage-and-networking/13-io-uring-and-modern-async-io.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [15. Kernel Bypass: DPDK, AF_XDP & SPDK](15-kernel-bypass-dpdk-af-xdp-and-spdk.md)
