[← OS Fundamentals Index](../README.md) · Chapter 05 of 22 · Track: Kernel & Concurrency

# 05. Tasks, clone/fork, COW & Containers

> **Linux has exactly one runnable object: `task_struct`.** "Process", "thread", and "container" are not distinct kernel primitives—they are different recipes for which pointers inside that single struct get shared versus isolated. And the kernel is not a background daemon; it is privileged code that borrows your thread in Ring 0.

## 1. The Engineering Problem

Your Spring Boot service sits behind an API gateway handling 20,000 requests/second: read a socket, hit Redis, query Postgres, publish to Kafka, write a response. Median latency is fine, p99 is 4 ms, and p99.9 spikes to 190 ms. You attach `async-profiler` to the Java Virtual Machine (JVM)—and the flame graph shows nothing hot and no lock contention. Then someone runs `top`:

```text
%Cpu(s): 41.2 us, 38.9 sy,  0.0 ni, 14.1 id,
          0.0 wa,  0.0 hi,  5.8 si,  0.0 st
```

Read those counters: 41.2% of the machine runs your bytecode (`us`, user time), **38.9% runs kernel code on your behalf** (`sy`, system time), and **5.8% runs software interrupts** (`si`, deferred network packet processing). Nearly half the CPU is executing kernel code invisible to your JVM profiler.

Worse, a week later the same 60 GiB-heap JVM calls `fork()` to run a tiny shell helper and either stalls for hundreds of milliseconds or fails outright with `ENOMEM`.

| Production Mystery | Hidden Kernel Mechanism |
| :--- | :--- |
| Where did 38.9% `sy` go? | Syscall entry/exit invisible to APM |
| Why is `si` pinned to CPU 3? | Network Interface Card (NIC) IRQ pin |
| Why does p99.9 spike at 100 ms? | Control Group (cgroup) quota period |
| Why did a 60 GiB `fork()` fail? | Copy-on-Write + overcommit accounting |

This chapter targets modern production Linux (**6.12 / 6.18 / 7.3 Long-Term Support (LTS)** and **7.4 mainline**, running **JDK 25 LTS / JDK 27**). It builds the kernel's task, `clone()`/`fork()`, Copy-on-Write (COW), namespace, and Control Group v2 (`cgroup v2`) model from first principles. For the instruction-by-instruction syscall path, hardware interrupts, and context-switch cost, continue directly to [Chapter 06](06-syscalls-interrupts-and-context-switches.md).

## 2. The Mental Model in One Picture

There is no "kernel process" you can `kill`. The kernel is a privileged library that **borrows your thread**. When your thread runs a `syscall` instruction, the same hardware core keeps executing—it flips from unprivileged Ring 3 (user mode) to Ring 0 (kernel mode), swaps to a kernel stack, and runs kernel functions on your thread's behalf.

```text
   ONE CPU CORE over 100 us of wall time
 ────────────────────────────────────────────────────
  Ring 3  ██████░░░░░░██████░░░███░░░░░░░██████
  (user)  your Java code
  Ring 0  ░░░░░░██████░░░░░░███░░░███████░░░░░░
  (kern)        read()      IRQ   schedule()
 ────────────────────────────────────────────────────
                ^           ^     ^
                syscall     hw    context
                entry       IRQ   switch
```

Think of the kernel as a mandatory servlet filter chain running at a higher trust level, invisible to your Application Performance Monitoring (APM) agent. Every `read()` is a `doFilter()` into Ring 0; every hardware interrupt is an unregistered filter hijacking whichever thread happened to hold the core.

| Doorway | Triggered By | Common Backend Trigger |
| :--- | :--- | :--- |
| Syscall | Your code | `read()`, `write()`, `futex()`, `epoll` |
| Interrupt | Hardware | NIC packet, timer tick, NVMe done |
| Context switch | Scheduler | Thread blocked or slice expired |

All three transitions operate on the same kernel object—`task_struct`—and are examined in full mechanical detail in [Chapter 06](06-syscalls-interrupts-and-context-switches.md).

## 3. How It Actually Works

### 3.1 `task_struct`, `clone()`, and `clone3()`

Java separates `Process` from `Thread`. Linux does not. The kernel defines a single schedulable structure—`task_struct` in `include/linux/sched.h`—with one instance per thread, always.

```text
    task_struct (ONE PER THREAD, no exceptions)
 ┌────────────────────────────────────────────────────┐
 │ pid   = 4711  <- unique per TASK (kernel thread)   │
 │ tgid  = 4700  <- Thread Group ID ("the PID")       │
 │ state, prio, sched_class, se (sched entity)        │
 │ stack -> private 16 KiB kernel stack               │
 ├────────────────────────────────────────────────────┤
 │ POINTERS (sharing these makes tasks "threads")     │
 │ mm      ──> mm_struct      (virtual address space) │
 │ files   ──> files_struct   (open FD table)         │
 │ fs      ──> fs_struct      (cwd, root, umask)      │
 │ sighand ──> sighand_struct (signal handlers)       │
 │ nsproxy ──> nsproxy        (the 8 namespaces)      │
 │ cgroups ──> css_set        (cgroup v2 membership)  │
 └────────────────────────────────────────────────────┘
```

Two tasks are "threads of one process" strictly when they share a Thread Group ID (`tgid`) and point to the same `mm_struct`, `files_struct`, `fs_struct`, and `sighand_struct`. They are "separate processes" when those pointers reference copies. Because of history, `getpid()` returns `tgid` while `gettid()` returns the kernel's internal `pid`—which is why `ps` shows one JVM line while `ps -eLf` shows forty.

`fork()`, `vfork()`, `pthread_create()`, `posix_spawn()`, and container runtimes are all thin wrappers over one creation primitive: `clone()` (and its modern superset `clone3()`). The flags decide which pointers get shared:

| `clone()` Flag | What Gets Shared | Typical Caller |
| :--- | :--- | :--- |
| `CLONE_VM` | Address space (`mm_struct`) | Threads, `vfork` |
| `CLONE_FILES` | File Descriptor (FD) table | Threads |
| `CLONE_FS` | Current Working Dir (CWD), root | Threads |
| `CLONE_SIGHAND` | Signal-handler table | Threads |
| `CLONE_THREAD` | Same `tgid` (thread group) | Threads |

To complete a POSIX thread, glibc adds `CLONE_SYSVSEM` (shares System V semaphore undo counts), `CLONE_SETTLS` (installs the Thread-Local Storage register), `CLONE_PARENT_SETTID`, and `CLONE_CHILD_CLEARTID`. That last flag writes the thread ID into userspace memory, then zeroes it and wakes a futex on exit—the exact mechanism powering `pthread_join()`.

```text
 pthread_create() = clone(
   CLONE_VM | CLONE_FS | CLONE_FILES | CLONE_SIGHAND
 | CLONE_THREAD | CLONE_SYSVSEM | CLONE_SETTLS
 | CLONE_PARENT_SETTID | CLONE_CHILD_CLEARTID)

 fork()           = clone(SIGCHLD)   // share nothing

 container launch = clone3(
   SIGCHLD | CLONE_NEWPID | CLONE_NEWNS | CLONE_NEWNET
 | CLONE_NEWIPC | CLONE_NEWUTS | CLONE_NEWUSER
 | CLONE_NEWCGROUP | CLONE_INTO_CGROUP)
```

**Why `clone3()` replaced `clone()`.** Legacy `clone()` packed flags into one integer word (running out of bits) and had inconsistent argument order across CPU architectures. `clone3()` passes a versioned `struct clone_args` by pointer so the ABI can evolve cleanly:

| `clone_args` Field | What It Controls |
| :--- | :--- |
| `flags` | 64-bit flag bitmask (room to grow) |
| `pidfd` | Output Process ID File Descriptor |
| `stack`, `stack_size` | Child stack base address and size |
| `set_tid`, `set_tid_size` | Requested PIDs per namespace (5.5+) |
| `cgroup` | Target cgroup FD with `CLONE_INTO_CGROUP` |

Two `clone3()` features closed long-standing production bugs:
- **`pidfd` eliminates the PID-reuse race.** Numeric PIDs wrap and get recycled; `kill(pid)` on a dead worker can silently murder an unrelated new process. A `pidfd` is a kernel handle bound to that exact `task_struct`. Supervisors like `systemd`, `runc`, and `crun` use `pidfd_send_signal()` and `poll()` it for exit notification without signal-handler races.
- **`CLONE_INTO_CGROUP` (Linux 5.7+) closes the container birth window.** Previously, runtimes forked a child and then wrote its PID into `cgroup.procs`. Between those two syscalls, the child ran *outside* its CPU and memory caps. `CLONE_INTO_CGROUP` births the task inside the target cgroup atomically.

### 3.2 `fork()`, `execve()`, and Copy-on-Write (COW)

`fork()` promises the child a private copy of the parent's entire address space. Copying a 60 GiB JVM heap literally at ~15 GB/s would freeze the process for 4 seconds—only for `execve()` to discard every byte microseconds later.

Linux avoids copying data with **Copy-on-Write (COW)**. On `fork()`, the kernel duplicates only the **page tables**, marks every writable page Read-Only (`RO`) in both parent and child, and increments each physical page's reference count. Both tasks read the same physical RAM until either one writes, triggering a hardware page fault (`#PF`) that copies that single 4 KiB page on demand.

```text
 BEFORE fork()              AFTER fork() (no data copied)
 ┌──────────┐               ┌──────────┐    ┌──────────┐
 │  parent  │               │  parent  │    │  child   │
 │ page tbl │               │ page tbl │    │ page tbl │
 └────┬─────┘               └────┬─────┘    └────┬─────┘
      │ RW                    RO │            RO │
      ▼                          ▼               ▼
 ┌──────────┐               ┌──────────────────────────┐
 │  page P  │               │     shared page P        │
 │ refcnt=1 │               │        refcnt=2          │
 └──────────┘               └──────────────────────────┘

 CHILD WRITES TO P:
   1. CPU raises #PF (write to RO page)
   2. kernel do_wp_page(): alloc P', memcpy 4 KiB
   3. map P' RW in child, decrement P refcnt -> 1
   4. remap P RW in parent, retry store instruction
```

COW makes small `fork()`s fast, but hides three sharp costs at scale:

1. **Page-table duplication is not free.** A 60 GiB heap mapped in 4 KiB pages requires `60 GiB ÷ 4 KiB = 15,728,640` Page Table Entries (PTEs). At 8 bytes per PTE, that is **120 MiB** of leaf page tables alone to walk and clone—causing tens to hundreds of milliseconds of pause before the child executes one instruction. With 2 MiB huge pages (see [Chapter 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md)), the same 60 GiB needs just `60 GiB ÷ 2 MiB = 30,720` entries—a **512× reduction**.
2. **The write storm.** Every COW fault pays a Ring 0 trap, a 4 KiB copy, and a Translation Lookaside Buffer (TLB) shootdown. When Redis runs `BGSAVE` via `fork()`, heavy concurrent writes mutate pages across the parent, triggering a COW storm that can double Resident Set Size (RSS) and spike latency.
3. **Strict overcommit accounting.** With `vm.overcommit_memory=2`, the kernel refuses to promise virtual memory it cannot back with RAM plus swap. Calling `fork()` from a 60 GiB JVM demands another 60 GiB of commit budget and returns `ENOMEM`—even though the child only wants to run `exec("/bin/sh")`.

**The modern fix.** Never call raw `fork()` from a large process just to spawn a command. `vfork()` skips page-table copying by sharing the parent's `mm_struct` and pausing the parent until `execve()`, but raw `vfork()` is notoriously fragile around stack corruption. Use `posix_spawn()`—which wraps `clone(CLONE_VM | CLONE_VFORK)` safely inside glibc so **zero page tables are duplicated**. Java's `ProcessBuilder` defaults to `posix_spawn` (since JDK 13, standard in JDK 25 LTS / JDK 27) for this reason; better still, spawn long-lived helper processes at startup while heaps are small.

**What `execve()` actually does.** Where `fork()` clones a handle (`git clone` with shared objects), `execve()` replaces the Executable and Linkable Format (ELF) program inside the *existing* `task_struct` (keeping PID and non-`FD_CLOEXEC` descriptors):

```text
 execve("/usr/bin/java", argv, envp)
   1. Open file; inspect first 128 bytes (binfmt:
      ELF, #! script, or binfmt_misc)
   2. Build brand-new mm_struct (drop old address space)
   3. mmap ELF segments: .text RX, .rodata R, .data RW
   4. mmap dynamic linker (ld.so) + user stack
   5. Map vDSO & vvar pages (userspace clock fast path)
   6. Push argv, envp, and auxiliary vector onto stack
   7. Reset signal handlers; close FD_CLOEXEC fds;
      apply setuid bits & LSM security policy checks
   8. Set RIP to ld.so entry point -> return to Ring 3
```

The **auxiliary vector** (`getauxval()`) passes hardware capabilities (`AT_HWCAP`, letting glibc pick AVX-512 `memcpy`), page size, and `AT_SYSINFO_EHDR`—the Virtual Dynamic Shared Object (vDSO) address used by fast `clock_gettime()` calls covered in [Chapter 06](06-syscalls-interrupts-and-context-switches.md).

### 3.3 Namespaces: Virtualizing What a Task Can See

There is no `struct container` in Linux. A container is an ordinary `task_struct` scheduled identically to your shell, with two pointer bindings: `nsproxy` isolates what global identifiers it can **see**, and `css_set` caps what hardware resources it can **use**.

```text
       THE SAME task_struct, TWO DIFFERENT VIEWS
 ┌───────────────────────┐   ┌─────────────────────────┐
 │      Host View        │   │     Container View      │
 │ PID 48213             │   │ PID 1                   │
 │ host: prod-07         │   │ host: a3f9c1            │
 │ sees 400 processes    │   │ sees 3 processes        │
 │ eth0 = 10.4.2.7       │   │ eth0 = 172.17.0.4       │
 │ uid 100000            │   │ uid 0 (container root!) │
 └───────────────────────┘   └─────────────────────────┘
   Same scheduler, same physical CPU, same page tables.
```

Linux provides **eight namespaces**, each toggleable independently via `clone()`/`clone3()` or `unshare()`:

| Namespace | Flag | What It Virtualizes |
| :--- | :--- | :--- |
| Mount | `CLONE_NEWNS` | Filesystem mount tree |
| PID | `CLONE_NEWPID` | Process IDs (new PID 1) |
| Network | `CLONE_NEWNET` | NICs, routes, ports, netfilter |
| IPC | `CLONE_NEWIPC` | Inter-Process Comm & msg queues |
| UTS | `CLONE_NEWUTS` | UNIX Time-Sharing hostname/NIS |
| User | `CLONE_NEWUSER` | User/Group ID (UID/GID) & caps |
| Cgroup | `CLONE_NEWCGROUP` | Visible cgroup root path |
| Time | `CLONE_NEWTIME` | `CLOCK_MONOTONIC` / `BOOTTIME` |

Two namespace mechanics directly drive production incidents and security design:

- **PID namespace & PID 1 semantics.** The first task in a PID namespace becomes PID 1 and inherits init duties: orphaned children reparent to it, and it must reap zombies via `waitpid()`. Critically, signals sent *from inside* the namespace to PID 1 are silently dropped unless PID 1 explicitly installed a handler. If PID 1 dies, the kernel `SIGKILL`s every other task in the namespace and further `fork()`s return `ENOMEM`. (`SIGKILL`/`SIGSTOP` from an ancestor namespace always succeed—that is how `kubelet` forcibly evicts pods.) Nesting caps at **32 levels**.
- **User namespaces (`CLONE_NEWUSER`) are the security keystone.** It is the only namespace an unprivileged process may create, mapping container UID 0 (`root`) to an unprivileged host UID such as `100000`. That powers rootless Podman/Docker and Kubernetes user-namespace isolation. For `seccomp`, Landlock, and Linux Security Modules (LSMs), see [Chapter 16](../05-isolation-time-and-tracing/16-boot-ipc-and-linux-security-primitives.md).

### 3.4 Control Groups v2 (`cgroup v2`) & PSI

Namespaces hide resources; **cgroup v2** meters and caps them. Unlike legacy cgroup v1 (which split controllers across separate directory trees), cgroup v2 exposes one **unified hierarchy** at `/sys/fs/cgroup`—now the universal standard across `systemd`, `containerd`, and Kubernetes.

```text
 /sys/fs/cgroup/
 ├── cgroup.controllers       ("cpu io memory pids")
 ├── cgroup.subtree_control   ("+cpu +memory +io +pids")
 └── kubepods.slice/
     └── burstable.slice/
         └── pod-a3f9/
             └── container-1/
                 ├── cgroup.procs    <- member PIDs
                 ├── cpu.max         "200000 100000"
                 ├── cpu.weight      100
                 ├── cpu.stat        nr_throttled, etc.
                 ├── memory.max      "2147483648"
                 ├── memory.high     "1932735283"
                 ├── io.max          "259:0 rbps=..."
                 ├── pids.max        "1024"
                 └── memory.pressure <- PSI stall stats
```

Two structural rules catch operators off guard: **top-down enabling** (a child can only use controllers activated in its parent's `cgroup.subtree_control`) and **no internal processes** (non-root interior nodes hold policy; only leaf cgroups may hold tasks in `cgroup.procs`).

| Controller File | Default | Control Semantics |
| :--- | :--- | :--- |
| `cpu.weight` | `100` | Proportional share (`1`–`10000`) |
| `cpu.max` | `max 100000` | Hard cap: `QUOTA PERIOD` (µs) |
| `memory.max` | `max` | Hard ceiling; triggers OOM kill |
| `memory.high` | `max` | Soft ramp; throttles & reclaims |
| `memory.low` | `0` | Best-effort reclaim protection |
| `io.max` | `max` | Per-device `rbps`/`wbps`/`riops` |
| `pids.max` | `max` | Fork-bomb cap on task count |

**Set `memory.high` before `memory.max`.** `memory.max` is a cliff—cross it and the Out-Of-Memory (OOM) killer shoots a process. Setting `memory.high` at ~90% of `memory.max` creates a braking zone that reclaims pages and throttles allocations so the JVM can GC and alerts can fire. Pair it with `memory.oom.group=1` so an OOM event terminates the whole container cleanly instead of leaving a half-dead sidecar.

**The 100 ms tail-latency cliff.** A Kubernetes pod with `limits.cpu: 1` sets `cpu.max = "100000 100000"` (100 ms of CPU every 100 ms period). If 16 JVM GC threads wake simultaneously on a 32-core host, they burn the entire 100 ms quota in `100 ms ÷ 16 = 6.25 ms` of wall time—and the kernel **freezes the container for the remaining 93.75 ms**, incrementing `nr_throttled` in `cpu.stat`. For the full Earliest Eligible Virtual Deadline First (EEVDF) scheduler, `cpu.max.burst`, and CPU-quota tuning playbook, see [Chapter 07](07-scheduling-eevdf-cgroups-and-isolation.md).

**Pressure Stall Information (PSI).** Every cgroup exposes `cpu.pressure`, `memory.pressure`, and `io.pressure`. Unlike load average—which conflates runnable tasks with uninterruptible disk waits—PSI reports the exact percentage of wall time tasks stalled waiting for a resource:

```text
cat /sys/fs/cgroup/kubepods.slice/cpu.pressure
  some avg10=12.44 avg60=9.81 avg300=6.02 total=8123441
  full avg10=0.00  avg60=0.00 avg300=0.00 total=0
```

`some` measures time when *at least one* task was stalled; `full` measures time when *every* task was stalled (zero forward progress). Built by Meta to drive production memory management, sustained `full` on `memory.pressure` is an imminent OOM signal far sharper than RSS alone.

## 4. In Production & Live Inspection

When you run `docker run` or schedule a Kubernetes pod, `runc` or `crun` executes the exact sequence from Section 3: `clone3()` with `CLONE_NEW* | CLONE_INTO_CGROUP`, stores the returned `pidfd` for race-free supervision, sets up the overlay filesystem and `pivot_root`, configures `veth` pairs inside the network namespace, drops capabilities, and calls `execve()` into your entrypoint.

Every thread, namespace, and cgroup binding maps directly to `/proc` and `/sys/fs/cgroup` on any live Linux box:

```text
 /proc/4700/              <- thread group ("the PID")
 ├── task/4700/           <- main thread
 ├── task/4711/           <- worker thread (same mm/fds)
 │   ├── status           -> Tgid: 4700, Pid: 4711
 │   ├── wchan            -> kernel sleep function
 │   ├── syscall          -> active syscall + args
 │   └── stack            -> live kernel stack trace
 └── cgroup               -> unified cgroup v2 path
```

```bash
# 1. List all kernel tasks (threads) for a JVM PID
ps -eLf | grep -E "UID|java"

# 2. See what kernel function & syscall a stuck thread
#    is blocked in (futex_wait, ep_poll, io_schedule)
cat /proc/<pid>/task/<tid>/status | grep -E "Tgid|Pid"
cat /proc/<tid>/wchan
cat /proc/<tid>/syscall
sudo cat /proc/<tid>/stack

# 3. Measure COW minor page-fault storms (e.g. Redis)
perf stat -e page-faults,minor-faults -p <pid> -- sleep 5

# 4. Inspect namespaces & cgroup v2 membership/throttling
lsns -p <pid>
cat /proc/<pid>/cgroup
cat /sys/fs/cgroup/cpu.max /sys/fs/cgroup/cpu.stat
cat /sys/fs/cgroup/memory.pressure

# 5. Build a toy container or enter a running pod's NS
unshare --fork --pid --mount-proc --uts bash
sudo nsenter -t <host_pid> -n -p ss -tanp
```

**Highest-leverage debugging habit.** When a JVM thread dump says `RUNNABLE` or `WAITING` with no obvious culprit, check `/proc/<tid>/wchan`—it immediately separates lock contention (`futex_wait`), disk I/O (`io_schedule`), and idle sockets (`ep_poll`). Before blaming your application for 100 ms tail spikes, check `nr_throttled` in `cpu.stat`.

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **Container isolation is not a Virtual Machine (VM) boundary.** Every container on a host shares one Linux kernel, one page cache, and one softirq pool. A kernel vulnerability escapes namespaces, and unaccounted `NET_RX` softirqs steal cycles across cgroup boundaries. For untrusted multi-tenant workloads, harden syscalls with `seccomp`/Landlock ([Chapter 16](../05-isolation-time-and-tracing/16-boot-ipc-and-linux-security-primitives.md)) or add a hardware VM boundary with Kernel-based Virtual Machine (KVM)/Firecracker—or a userspace sandbox kernel like gVisor ([Chapter 17](../05-isolation-time-and-tracing/17-virtualization-microvms-and-confidential-compute.md)).
- **PID 1 signal dropping and zombie leaks.** Running `ENTRYPOINT ["java", "-jar", "app.jar"]` makes the JVM PID 1. If the runtime lacks an explicit `SIGTERM` handler—or spawns subprocesses without reaping them—`docker stop` silently drops `SIGTERM` until `SIGKILL` hits 10 seconds later, dropping in-flight requests, while unreaped zombie children (`Z` state) stay pinned in `task_struct` until `pids.max` rejects new tasks. Always run under a lightweight init (`tini`, `dumb-init`, or `--init`) when your process spawns helpers.
- **`fork()` inside a multithreaded process is a deadlock trap.** `fork()` clones *only the calling thread* into the child while copying memory as-is. Any lock held by another thread in the parent stays permanently locked in the child—even glibc's internal `malloc()` lock—so calling non-async-signal-safe functions before `execve()` deadlocks. Always prefer `posix_spawn()` or spawn worker helpers at startup before heaps grow and thread pools spin up.
- **Why Linux's `task_struct` model beats alternatives for most backends:**

| Alternative | Promise | Production Trade-Off |
| :--- | :--- | :--- |
| Microkernel (seL4) | Userspace drivers | Every driver call pays IPC |
| Unikernel (Unikraft) | Zero ring switches | No `fork`, shell, or `perf` |
| Sandboxed (gVisor) | Strong syscall wall | Extra transition per syscall |
| Green threads (JDK 25) | ~170 ns switches | Syscalls still hit Ring 0 |

Java 21+ / JDK 25 LTS virtual threads and Go goroutines make *context switches* nearly free in user space, but they do not eliminate kernel syscall overhead or blocking-syscall pinning—pair them with non-blocking I/O or `io_uring` rather than treating them as a kernel replacement.

**When not to over-optimize.** Do not swap containers for microVMs on trusted single-tenant services, and do not hand-roll `clone3()` wrappers when glibc `posix_spawn()` and Java `ProcessBuilder` already bypass COW. Check `/proc/<tid>/wchan`, `cpu.stat`, and `memory.pressure` first—most "kernel mysteries" are one misconfigured limit or a missing PID 1 init.

## 6. 60-Second Cheat Sheet

- **One object:** Linux schedules only `task_struct`. Threads share `mm`, `files`, `fs`, `sighand`, and `tgid`; processes copy them; containers isolate `nsproxy` and bind `css_set`.
- **`clone3()` fixes two classic races:** `pidfd` eliminates PID-reuse kill bugs; `CLONE_INTO_CGROUP` prevents newly spawned containers from running outside limits at birth.
- **COW math:** Forking a 60 GiB JVM duplicates 15.7M 4 KiB PTEs (120 MiB of page tables) unless 2 MiB huge pages (30,720 entries) or `posix_spawn()` (`CLONE_VM | CLONE_VFORK`) is used.
- **Redis `BGSAVE` & overcommit:** Heavy writes during a COW snapshot double RSS; strict `vm.overcommit_memory=2` fails large-heap `fork()` with `ENOMEM`.
- **8 namespaces + cgroup v2:** Mount, PID, Net, IPC, UTS, User, Cgroup, Time control visibility; unified `/sys/fs/cgroup` enforces `cpu`, `memory`, `io`, and `pids` budgets.
- **PID 1 & `memory.high`:** Run an init reaper (`tini`) so `SIGTERM` works and zombies don't exhaust `pids.max`; set `memory.high` (~90% of `memory.max`) plus `memory.oom.group=1` to turn OOM cliffs into ramps.
- **Live triage:** `/proc/<tid>/wchan` reveals exact kernel sleep states; `cpu.stat` (`nr_throttled`) catches 100 ms quota cliffs; `memory.pressure` (PSI `full`) predicts OOM before it hits.

**Previous:** [04. Allocators, Fragmentation & NUMA](../01-hardware-and-memory/04-allocators-fragmentation-and-numa.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [06. Syscalls, Interrupts & Context Switches](06-syscalls-interrupts-and-context-switches.md)
