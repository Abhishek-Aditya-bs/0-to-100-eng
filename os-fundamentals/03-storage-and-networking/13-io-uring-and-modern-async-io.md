[← OS Fundamentals Index](../README.md) · Chapter 13 of 21 · Track: Storage & Networking

# 13. io_uring & Modern Async I/O

> **`epoll` tells you *when you may act* and still charges a system call to act — and it fails completely on regular disk files. `io_uring` places two lock-free ring buffers in shared memory between your process and the kernel so *N* I/O operations cost roughly one syscall (or zero), turning I/O from a chatty conversation into an asynchronous queue.**

---

## 1. The Engineering Problem

A modern Non-Volatile Memory Express (NVMe) Solid-State Drive (SSD) answers a 4 KiB random read in 70–100 µs and delivers 300,000+ I/O Operations Per Second (IOPS). Twenty drives in one host mean six million IOPS — your application must ask six million times a second.

Every `read()` crosses the user/kernel boundary: privilege switch, stack switch, and under Kernel Page-Table Isolation (KPTI) plus branch hardening, Translation Lookaside Buffer (TLB) flushes and L1 instruction cache pollution ([Chapter 06](../02-kernel-and-concurrency/06-syscalls-interrupts-and-context-switches.md)). On a mitigations-on x86 server, one syscall costs ~250–300 ns.

At 1,000,000 ops/s with two syscalls per op (submit + harvest):

```text
CPU burned = ops/s × syscalls/op × syscall_cost
           = 1,000,000 × 2 × 300 ns
           = 0.60 cores (60% of a core, zero bytes moved)
```

Blocking I/O is worse: a cold-page `read()` puts the thread to sleep, evicts its caches, and forces a scheduler wakeup. Every I/O API tries to dodge three separate taxes: **(1) boundary crossings**, **(2) blocking sleeps**, and **(3) kernel↔user data copies**. `epoll` dodges (2). `io_uring` dodges (1) and (2), and with zero-copy modes, (3).

Think of Java Database Connectivity (JDBC): calling `update()` inside a loop pays one network round trip per row; `addBatch()` / `executeBatch()` pays one round trip for *N* rows. **`io_uring` is `executeBatch()` for system calls.**

Why legacy Linux I/O APIs stalled ([Chapter 12](12-sockets-epoll-tcp-tuning-and-c10m.md) covers `epoll` internals):

| API | Model | Why It Stalled |
| :--- | :--- | :--- |
| `select` / `poll` | Readiness | O(n) rescan of all fds per call; `select` caps at 1024 |
| `epoll` | Readiness | 2+ syscalls/op; **returns `EPERM` / always-ready on files** |
| POSIX AIO | Fake async | Userspace glibc thread pool; no kernel async path |
| Linux AIO | Completion | `O_DIRECT` only; silently sync on buffered; can block |
| **`io_uring`** | Completion | Shared rings; files, sockets & 65+ syscalls batched |

That second `epoll` wall is why every "async" runtime — `libuv` (Node.js), Tokio, Netty, and JDK New I/O (NIO) — quietly hides a background thread pool for regular disk files. Linux AIO (`io_submit` / `io_getevents`) only worked asynchronously with `O_DIRECT`, ignored sockets and metadata (`openat`, `statx`), and `io_submit()` itself could block on block-layer tag exhaustion or inode locks.

`io_uring` is not "faster `epoll`." It is a generic asynchronous **syscall submission interface** covering 65+ operations (`read`, `recv`, `openat`, `statx`, `socket`, `futex_wait`, `ftruncate`).

---

## 2. The Mental Model in One Picture

At startup, `io_uring_setup()` allocates two lock-free ring buffers and an array of job descriptors in kernel memory, which you `mmap()` once into your process. It is literally an LMAX Disruptor ([Chapter 09](../02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md)) with the Linux kernel as the counterparty:

```text
  USER SPACE (your event loop)
  1. Fill 64B SQE in sqe[tail & mask]
  2. store_release(sq.tail, t + 1)
  5. load_acquire(cq.tail) -> read CQEs -> update cq.head
           |                                   ^
           v                                   |
  +----------------------------------------------------+
  |  SHARED MEMORY (mmap'd once at startup)            |
  |                                                    |
  |  [ SQ Ring ] -> [ SQE Array ]     [ CQ Ring ]      |
  |   head  (K)      sqe[0]  64B       head  (U)       |
  |   tail  (U)      sqe[1]  64B       tail  (K)       |
  |   mask           ...               mask            |
  |   flags (K)      sqe[n-1]          cqe[] 16B each  |
  |   array[] (opt)                    overflow (K)    |
  +----------------------------------------------------+
           |                                   ^
           v                                   |
  KERNEL (on io_uring_enter or SQPOLL thread)
  3. load_acquire(sq.tail) -> consume SQEs -> sq.head
  4. execute async -> write CQE -> store_release(cq.tail)

  (U) = written by user   (K) = written by kernel
```

Only three syscalls exist for the entire API:
- `io_uring_setup(entries, params)` — called once at startup to create the rings and return `mmap` offsets.
- `io_uring_enter(fd, to_submit, min_complete, flags)` — submits a batch of *N* SQEs and/or waits for completions.
- `io_uring_register(fd, op, arg, nr)` — pins long-lived files, buffers, ring descriptors, or Network Interface Card (NIC) queues.

**Ring math and memory ordering:**
- Ring sizes are always powers of two, so slot indexing uses a bitmask (`index = counter & (entries - 1)`), never modulo.
- `head` and `tail` are free-running 32-bit unsigned counters that never reset; `in_flight = tail - head` stays exact across 4-billion-op wraparound.
- **Acquire/release barriers are mandatory** ([Chapter 08](../02-kernel-and-concurrency/08-memory-models-barriers-and-futexes.md)). Without `store_release(sq.tail)`, a weakly ordered CPU like ARM64 (AWS Graviton) can publish `tail` before the SQE body becomes visible, causing the kernel to execute garbage. Use `liburing` rather than hand-rolling barriers.
- The kernel places SQ and CQ rings on separate cache lines to prevent false sharing ([Chapter 02](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)). Modern setups combine `IORING_FEAT_SINGLE_MMAP` (one mapping for both rings), `IORING_SETUP_NO_SQARRAY` (drops the redundant `array[]` index chase), and optionally `IORING_SETUP_NO_MMAP` (place rings on user-controlled hugepages).

---

## 3. How It Actually Works

### 3.1 SQE/CQE Layouts & Eliminating Residual Taxes

Every **Submission Queue Entry (SQE)** is a 64-byte tagged union (128 bytes with `IORING_SETUP_SQE128` for raw NVMe commands). Every **Completion Queue Entry (CQE)** is 16 bytes (32 bytes with `IORING_SETUP_CQE32`):

```text
  struct io_uring_sqe (64 bytes, 128B w/ SQE128)
  +------+--------+-----------------------------------+
  | Off  | Field  | Meaning                           |
  +------+--------+-----------------------------------+
  |  0   | opcode | IORING_OP_READ, _RECV, _OPENAT... |
  |  1   | flags  | IOSQE_* per-op modifiers          |
  |  2   | ioprio | priority / op-specific flags      |
  |  4   | fd     | fd, or registered fixed-file idx  |
  |  8   | off    | file offset (or addr2 / cmd_op)   |
  | 16   | addr   | user buffer pointer               |
  | 24   | len    | byte count / iovec count          |
  | 28   | opflag | rw_flags / msg_flags              |
  | 32   | udata  | 64-bit tag echoed verbatim in CQE |
  | 40   | bufidx | fixed buffer idx or buffer group  |
  | 42   | pers   | registered credential personality |
  | 44   | fidx   | file_index / splice_fd_in         |
  | 48   | ext    | 16B union (addr3 / pad)           |
  +------+--------+-----------------------------------+

  struct io_uring_cqe (16 bytes, 32B w/ CQE32)
  +---------------------------------------------------+
  | u64 user_data | your correlation tag from SQE     |
  | s32 res       | syscall return value, or -errno   |
  | u32 flags     | F_MORE, F_BUFFER, F_NOTIF, etc.   |
  +---------------------------------------------------+
```

Notice `errno` does not exist: failures return `-EINVAL` directly in `cqe->res` because `errno` is thread-local while a completion may be reaped asynchronously, just like a Java `CompletableFuture` carrying its exception.

Once batching removes the syscall tax, three hidden per-op kernel taxes surface — and `io_uring` hoists each out of the hot path:

1. **Registered Files (`IORING_REGISTER_FILES`):** Normally every op calls `fget`/`fput`, doing two atomic reference-count read-modify-writes on a shared `struct file` cache line. Registering an fd array takes the reference once; SQEs set `IOSQE_FIXED_FILE` and pass the table index. `IORING_REGISTER_FILES_UPDATE` and `IORING_REGISTER_FILE_ALLOC_RANGE` let long-lived servers install accepted sockets directly into fixed slots without ever materializing a real fd. Register the ring fd itself (`IORING_REGISTER_RING_FDS`) to skip `fget`/`fput` on `io_uring_enter()`.
2. **Registered Buffers (`IORING_REGISTER_BUFFERS`):** For Direct Memory Access (DMA), the kernel normally walks page tables (`get_user_pages()`), pins pages, builds a scatter-gather list, and unpins on every op. Pre-registering `iovec` ranges pins them once for `READ_FIXED`/`WRITE_FIXED` (and vectored `READV_FIXED`/`WRITEV_FIXED`). Pinned pages count against `RLIMIT_MEMLOCK`; thread-per-core apps share registrations via `IORING_REGISTER_CLONE_BUFFERS`.
3. **Provided Buffer Rings (`IORING_REGISTER_PBUF_RING`):** With 1M idle connections, pre-allocating a 16 KiB receive buffer per socket wastes 16 GiB of RAM. Instead, register a ring of pooled buffers under a `buf_group` and submit receives with `IOSQE_BUFFER_SELECT` and no address:

```text
  1M armed multishot RECVs (0 buffers committed upfront)
         |
         v  data arrives on conn #418,201
  [ Provided Buffer Ring: grp 0 -> buf0, buf1, ... bufN ]
         |  kernel pops buf #37, copies 1460B into it
         v
  CQE { udata=418201, res=1460, flags=F_BUFFER|(37<<16) }
         |  app parses payload, pushes #37 back on ring
         v
  ring tail++  (zero syscalls; -ENOBUFS if pool empties)
```

You size the pool for *concurrent in-flight messages* (e.g., 20,000), not total connections (1,000,000).

### 3.2 Kernel Composition: Links, Multishot & Cross-Ring Ops

Batching removes crossings; in-kernel composition removes userspace round trips between dependent steps:

- **Chained Links (`IOSQE_IO_LINK`):** Execute SQE 1 only after SQE 0 succeeds (failure cancels the chain with `-ECANCELED`; `IOSQE_IO_HARDLINK` continues past errors; `IOSQE_IO_DRAIN` waits for *all* prior ops, useful before `fsync`). Linking `IORING_OP_LINK_TIMEOUT` attaches a kernel-enforced per-op deadline without user timer wheels. Note: links express linear chains only, never a Directed Acyclic Graph (DAG).

```text
  SQE 0: openat(seg-42.log)  [IO_LINK | CQE_SKIP_SUCCESS]
           |
           v  (runs only if SQE 0 succeeds)
  SQE 1: read(fd, buf, 4K)   [IO_LINK]
           |
           v  (runs only if SQE 1 succeeds)
  SQE 2: close(fd)           [CQE_SKIP_SUCCESS]

  Result: 1 io_uring_enter() -> 3 ops, 1 CQE (read only)
```
- **Multishot (`IORING_CQE_F_MORE`):** Submit once, harvest endless CQEs while `F_MORE` remains set. Available for `accept`, `recv`, `poll`, `IORING_OP_READ_MULTISHOT`, and `IORING_OP_EPOLL_WAIT` (draining a legacy `epoll` set inside a ring for incremental migration). Accepting 50,000 connections/sec takes **one** SQE total instead of 50,000/sec.
- **Cross-Ring Messaging (`IORING_OP_MSG_RING`):** Injects a CQE straight into another thread's ring — zero `eventfd`, zero pipes, and zero syscalls on the receiving core in shard-per-core architectures.
- **Passthrough (`IORING_OP_URING_CMD`) & Uncached Reads:** `URING_CMD` with `SQE128` submits raw NVMe commands (bypassing most of the block layer — ~90% of SPDK inside the kernel) and powers `ublk` userspace block drivers. Separately, `RWF_UNCACHED` (Linux 6.14+) reads/writes through the page cache and immediately evicts the pages, cutting CPU roughly in half and improving throughput by 65% on large scans where `kswapd` otherwise burned 28/32 cores — without `O_DIRECT` alignment traps ([Chapter 10](10-storage-page-cache-nvme-and-filesystems.md)).
- **eBPF Inside `io_uring` (Linux 7.1+):** Attaching a BPF `struct_ops` loop (`bpf_io_uring_submit_sqes()`, `bpf_io_uring_get_region()`) lets verified kernel bytecode drive follow-up SQEs without returning to userspace ([Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)).

### 3.3 `SQPOLL`, `IOPOLL` & Completion Delivery Flags

Even batched rings call `io_uring_enter()` to notify the kernel. **`IORING_SETUP_SQPOLL`** eliminates that last syscall: a kernel thread spins on `sq.tail`, starting work as soon as you release-store it.

To avoid burning 100% CPU when idle, the poller sleeps after `sq_thread_idle` ms and sets `IORING_SQ_NEED_WAKEUP` in `sq.flags`. Your loop must check that bit after publishing and call `io_uring_enter(..., IORING_ENTER_SQ_WAKEUP)` if set — omitting this causes silent stalls (`liburing` handles it). Pin the poller with `IORING_SETUP_SQ_AFF` / `sq_thread_cpu`, and share one poller across rings with `IORING_SETUP_ATTACH_WQ`.

The IBM Research / VU Amsterdam SYSTOR '22 study (mitigations-on Xeon, Intel NVMe) exposed `SQPOLL`'s sharpest cliff:

| Config | Syscalls/op (QD 128) | Peak KIOPS (1 core) | Peak KIOPS (2 cores) |
| :--- | :--- | :--- | :--- |
| `libaio` | 2.00 | 145 | 150 |
| Best `io_uring` | 1.01 | 171 | 260 |
| `io_uring` + `SQPOLL` | 0.00 | **13** (8 ms p50!) | 260 |
| SPDK (bypass) | 0.00 | 305 | 313 |

On **one shared core**, the poller fights your thread and collapses throughput to **13 KIOPS** with 8 ms median latency. Given its own isolated core, `SQPOLL` jumps to 260 KIOPS — within 10–15% of Storage Performance Development Kit (SPDK) while keeping the filesystem, permissions, and quotas.

Independently, **`IORING_SETUP_IOPOLL`** (and sleep-then-poll `HYBRID_IOPOLL`) busy-polls NVMe completion queues on `O_DIRECT` I/O to eliminate interrupt and `softirq` latency, while **`IORING_REGISTER_NAPI`** drives NIC New API (NAPI) busy-polling directly from the ring ([Chapter 11](11-network-rx-tx-path-napi-and-steering.md)).

**Completion delivery (`task_work`) decides tail latency.** By default, the kernel may send an Inter-Processor Interrupt (IPI) to yank your thread mid-loop and process completions. Production rings override defaults with four flags:

| Flag | Effect |
| :--- | :--- |
| `SINGLE_ISSUER` | Promises one thread submits; enables internal lock elision |
| `DEFER_TASKRUN` | Runs completions *only* during `GETEVENTS` (no surprise IPIs) |
| `COOP_TASKRUN` | Avoids forced IPIs; runs work on natural kernel transitions |
| `TASKRUN_FLAG` | Sets `IORING_SQ_TASKRUN` so user sees pending work lock-free |

**The standard high-performance recipe:** one ring per core + `SINGLE_ISSUER` + `DEFER_TASKRUN` + registered files + provided buffer ring + **CQ sized at 2× SQ** (`IORING_SETUP_CQSIZE`, or `RESIZE_RINGS`). Multishot ops and zero-copy notifications emit more CQEs than SQEs; overflowing the CQ spills to a slow kernel list and wrecks tail latency.

### 3.4 Zero-Copy TX (`SEND_ZC`) & Zero-Copy RX (`ZCRX`)

**Transmit (`IORING_OP_SEND_ZC` / `SENDMSG_ZC`):** Instead of copying into a kernel `sk_buff`, the NIC DMAs straight from your memory. Because you cannot mutate that buffer until DMA finishes, every send emits **two** CQEs:

```text
  submit SEND_ZC (udata=0x11, len=65536)
    |
    v
  CQE 1 { udata=0x11, res=65536, flags=F_MORE }
          -> send accepted; DO NOT reuse buffer yet
    |
    v
  CQE 2 { udata=0x11, res=0, flags=F_NOTIF }
          -> NIC DMA finished; buffer is yours again
```

Page-pinning bookkeeping means `SEND_ZC` only beats copying above a few tens of KiB per send; measure your crossover.

**Receive (`ZCRX`):** Introduced in Linux 6.15 and matured through 6.18–7.4, Zero-Copy RX uses NIC hardware Layer-4 header/data split so TCP headers stay in the kernel while payloads land straight in userspace memory:

```text
            Incoming TCP Packet (200G+ NIC)
                           |
                           v
           +-------------------------------+
           |  NIC L4 Header / Data Split   |
           +---------------+---------------+
                           |
            headers        |        payload
       +-------------------+-------------------+
       v                                       v
  Kernel TCP Stack                    User Registered Area
  (ACKs, cwnd, ss,                    (DMA direct; up to
   netfilter, tcpdump)                 32 KiB buffers)
       |                                       |
       +-------------------+-------------------+
                           v
    CQE32 (offset+len) -> parse -> Refill Ring tail++
```

`ZCRX` requires `ethtool`-configured header/data split, flow steering, and Receive Side Scaling (RSS), plus `SINGLE_ISSUER`, `DEFER_TASKRUN`, `CQE32`/`CQE_MIXED`, and multishot `IORING_OP_RECV_ZC`. With support for **large receive buffers (>4 KiB up to 32 KiB)**, `ZCRX` cuts CPU overhead by up to **~30% on 200G+ NICs** while preserving Linux TCP congestion control and observability — unlike Data Plane Development Kit (DPDK) or `AF_XDP` ([Chapter 15](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md)).

### 3.5 Worked Micro-Example: Counting Every Crossing

Task: read 4 KiB from four cold log segments on an `entries = 8` ring (`mask = 7`), starting empty at `sq_head = sq_tail = 6`:

```text
  slot(6) = 6 & 7 = 6    slot(8) = 8 & 7 = 0  (wrapped)
  slot(7) = 7 & 7 = 7    slot(9) = 9 & 7 = 1
  store_release(sq_tail, 10)  ->  in_flight = 10 - 6 = 4
```

Count the crossings across approaches for those four reads:

| Approach | Syscalls | Parking / Notes |
| :--- | :--- | :--- |
| Blocking `pread` × 4 | 4 | 4 thread sleeps + context switches |
| `epoll` + thread pool | 4 + handoffs | `epoll` cannot watch files; pool blocks |
| `io_uring` (batch of 1) | **8** | 4 submits + 4 waits (**slower than sync!**) |
| `io_uring` (batch of 4) | **2** | 1 submit + 1 wait (0.5 syscalls/op) |
| `io_uring` + `SQPOLL` | **0** | Kernel poller drains `sq_tail` directly |

By Little's Law, sustaining 1,000,000 IOPS on an 80 µs NVMe drive requires `1,000,000 × 0.000080 = 80` ops in flight — **80 SQEs on one thread**, not 80 parked OS threads.

At 1,000,000 ops/s (300 ns/syscall):
- **`epoll` + `read`/`write` or `libaio` (2.0 syscalls/op):** **0.60 CPU cores** burned on syscalls plus 2M atomic `fget`/`fput` refcounts/sec.
- **`io_uring` (batch 64 + registered files + multishot + `DEFER_TASKRUN`, ~0.031 syscalls/op):** **0.009 CPU cores** (<1% of a core) and zero per-op `fget`/`fput` atomics.
- **`io_uring` + `SQPOLL`:** 0.00 syscall CPU + 1 dedicated poller core.

---

## 4. In Production & Live Inspection

On modern LTS and mainline Linux (**6.12 / 6.18 / 7.3 LTS** and **7.4 mainline**), `io_uring` drives major storage and networking engines:

- **PostgreSQL 18+:** Ships native async reads via `io_method` (`sync`, `worker` default, or `io_uring` with `--with-liburing`). On an AWS `c7i.8xlarge` cold-cache 3.5 GiB sequential scan (pganalyze benchmark): PG17 took **15.8 s**, PG18 `sync` **15.1 s**, `worker` **10.1 s**, and `io_uring` **5.7 s** (2.6× faster, zero SQL changes; inspect via `pg_aios`; `effective_io_concurrency` default jumped from 1 to 16). Reads only (sequential/bitmap scans, `VACUUM`); PostgreSQL defaults to `worker` because containers often block `io_uring`.
- **ScyllaDB & Redpanda (Seastar):** Auto-probes backends in priority order: `io_uring` → `asymmetric_io_uring` → `linux-aio` → `epoll`.
- **TigerBeetle & RocksDB:** Pair `io_uring` with `O_DIRECT` for deterministic multi-read batching (TigerBeetle even runs directly on raw block devices without a filesystem).
- **JVM & Netty:** The JDK's NIO `Selector` and virtual threads remain `epoll`-based on Linux. Netty 4.2+ includes `IoUringEventLoopGroup` in core (swap from `EpollEventLoopGroup`), requiring off-heap direct byte buffers and an `epoll` fallback when running inside restricted containers.
- **Rust (`Tokio` vs `glommio`/`monoio`/`compio`):** Tokio keeps `epoll` (`mio`) as default and gates `io_uring` behind opt-in features (`tokio-uring`), because completion-based I/O conflicts with Rust's `Drop`-based buffer ownership.
- **Benchmarking (`fio` / `liburing`):** `fio --ioengine=io_uring --fixedbufs --registerfiles` is the standard storage harness.

**Live inspection:** `strace` is nearly useless on `io_uring` — it only prints `io_uring_enter()` while hiding every op inside the ring. Inspect rings via kernel counters, `fdinfo`, and tracepoints ([Chapter 18](../05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md)):

```bash
# 1. Compare enter syscalls vs actual submitted ops
perf stat -p <pid> \
  -e syscalls:sys_enter_io_uring_enter \
  -e io_uring:io_uring_submit_req -- sleep 5

# 2. Inspect live ring state, overflow & registered slots
cat /proc/<pid>/fdinfo/<ring_fd>
# Check: SqHead, SqTail, CQOverflow, UserFiles, UserBufs

# 3. Trace failed or slow completions with bpftrace
bpftrace -e 'tracepoint:io_uring:io_uring_complete
  /args->res < 0/ { @[args->res] = count(); }'

# 4. Check host-wide io_uring policy
sysctl kernel.io_uring_disabled kernel.io_uring_group
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

### The Security Surface & Container Reality

`seccomp` (secure computing mode) inspects syscall numbers at the `syscall` instruction. `io_uring` is a **second syscall surface** that `seccomp` cannot see inside:

```text
  openat()         -> seccomp -> DENIED
  connect()        -> seccomp -> DENIED
  io_uring_enter() -> seccomp -> ALLOWED
       |
       +-> SQE: IORING_OP_OPENAT   (bypassed seccomp!)
       +-> SQE: IORING_OP_CONNECT  (bypassed seccomp!)
```

Following a string of kernel privilege-escalation exploits across async worker credentials and refcounting, Google disabled `io_uring` in Android, ChromeOS, and fleet servers, and Docker removed `io_uring_setup`, `io_uring_enter`, and `io_uring_register` from its default `seccomp` profile. Inside standard Docker/Kubernetes pods, `io_uring_setup()` returns `-EPERM` unless you ship a custom allowlisting profile.

Four kernel defenses now exist ([Chapter 16](../05-isolation-time-and-tracing/16-boot-ipc-and-linux-security-primitives.md)):
1. **`kernel.io_uring_disabled` sysctl:** `0` = open; `1` = `CAP_SYS_ADMIN` or `kernel.io_uring_group` only; `2` = blocked for all.
2. **Container `seccomp` allowlisting:** explicitly permitting the three `io_uring_*` syscalls after security review.
3. **Per-ring allowlists:** create with `IORING_SETUP_R_DISABLED`, register allowed opcodes via `IORING_REGISTER_RESTRICTIONS`, then call `IORING_REGISTER_ENABLE_RINGS`.
4. **Task-level restrictions (`IORING_REGISTER_RESTRICTIONS_TASK`):** attaches immutable, `fork`-inherited allowlists and classic BPF filters to the calling task (usable unprivileged, closing the "just spawn a second unrestricted ring" loophole). Also treat `IORING_REGISTER_PERSONALITY` (per-SQE credential switching) with the same caution as `setuid`.

### Critical Gotchas & Triage

- **Completion-time buffer ownership (Use-After-Free):** Submitting a read loans your buffer to the kernel until the CQE arrives — even after cancellation or socket close. Freeing early lets kernel DMA corrupt your heap. Always pin/refcount off-heap buffers until CQE harvest.
- **Batch-of-1 regression:** Submitting and waiting one op at a time does 2 syscalls/op plus ring overhead — slower than blocking I/O.
- **Shared-core `SQPOLL` collapse:** Never enable `SQPOLL` without an isolated CPU core; contention cuts throughput 10×+ and spikes p50 into milliseconds.
- **CQ overflow:** If `CQOverflow > 0` in `fdinfo`, double `cq_entries` (`2× SQ`) immediately.

### When `epoll` Is Still the Right Answer

- **Not syscall-bound:** If a microservice spends 200 µs on Transport Layer Security (TLS), JSON parsing, and business logic, 600 ns of syscalls is 0.3% of latency. Run `perf` first.
- **Locked-down containers:** Managed Kubernetes `PodSecurity` baselines block `io_uring`, and an untested fallback path will fail in production.
- **Cross-platform portability:** `epoll`, `kqueue`, and Windows IOCP fit readiness abstractions cleanly; completion semantics require separate buffer-lifetime designs.
- **Existing Netty / Go / Tokio sockets under ~100k ops/s/core:** Socket gains are noise compared to ownership bug risk.
- **The hybrid rule:** Use `io_uring` for **storage** (where `epoll` structurally fails) and keep sockets on `epoll` — exactly what PostgreSQL 18 did — or migrate incrementally via `IORING_OP_EPOLL_WAIT`.

---

## 6. 60-Second Cheat Sheet

- **Core shift:** `epoll` reports readiness (2+ syscalls/op, broken for regular disk files); `io_uring` queues completions across shared `mmap`'d SQ/CQ rings (`executeBatch()` for syscalls).
- **Ring mechanics:** Power-of-two bitmask indexing, free-running `tail - head` wraparound, mandatory acquire/release barriers (`liburing`), 64B SQEs (`128B` for NVMe), 16B CQEs (`res = -errno`, no thread-local `errno`).
- **Hoist per-op taxes:** Register files (skip `fget`/`fput` atomics), register buffers (skip per-op `get_user_pages()` DMA pinning), and use provided buffer rings (`PBUF_RING`) to size memory for active traffic, not idle connections.
- **Production flag recipe:** One ring per core + `SINGLE_ISSUER` + `DEFER_TASKRUN` (kills surprise IPIs) + CQ sized `2× SQ` + multishot `accept`/`recv` + `IOSQE_IO_LINK` chains.
- **`SQPOLL` rule:** Zero syscalls on hot path, but trades a dedicated isolated core; sharing a core collapses throughput (13 vs 260 KIOPS).
- **Zero-copy:** `SEND_ZC` emits two CQEs (`F_MORE` then `F_NOTIF` when NIC DMA completes); `ZCRX` (up to 32 KiB buffers, ~30% CPU savings on 200G+ NICs) uses NIC header/data split so Linux keeps TCP congestion control and `tcpdump`.
- **Security & pragmatism:** Blocked by default in Docker `seccomp` (`-EPERM`) because it bypasses syscall filtering; restrict rings/tasks, pin buffers until CQE arrival, and keep `epoll` when you are not syscall-bound.

---

**Previous:** [12. Sockets, epoll, TCP Tuning & C10M](12-sockets-epoll-tcp-tuning-and-c10m.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [14. eBPF, XDP & Kernel Observability](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)
