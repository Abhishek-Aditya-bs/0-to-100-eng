[← OS Fundamentals Index](../README.md) · Chapter 16 of 22 · Track: Isolation, Time & Tracing

# 16. Boot, IPC & Linux Security Primitives

> **Every isolation wall in Linux carries a dual bill: attacker effort on one axis, and nanoseconds per crossing on the other.** Once you can price both axes, firmware boot, shared memory, capabilities, `seccomp`, and Landlock stop being four disconnected subsystems and become one continuous trust ladder.

---

## 1. The Engineering Problem

A typical backend service — say, a Java Virtual Machine (JVM) microservice running inside a Kubernetes pod on an EC2 instance — sits behind four distinct walls. On a bad day, all four bill you at once:

| Wall | Failure Cost in Production |
| :--- | :--- |
| **Boot** | 40 s cold boot slows autoscaling and rollbacks |
| **Process / IPC** | ~14 µs per hop on unnecessary loopback TCP |
| **Sandbox** | One `CAP_SYS_ADMIN` turns a bug into host root |
| **Hypervisor** | VM exit storm turns a 200 ns op into 20 µs |

Engineers routinely measure HTTP and Kafka hops while treating local OS boundaries as free. Yet a Unix Domain Socket (UDS) hop and a loopback TCP hop look identical in application code while differing by ~2× in latency. Likewise, a hardened container and a microVM look identical behind `docker run` while exposing vastly different kernel attack surfaces.

There is no absolute "secure" or "fast." Every mechanism in this chapter — and in [Chapter 17](17-virtualization-microvms-and-confidential-compute.md) — is a point on the trade-off plane between **how much an attacker must break** and **how many nanoseconds each crossing costs**.

---

## 2. The Mental Model in One Picture

Read this trust and isolation ladder from bottom to top. Boot establishes and proves the base; every rung above trades higher crossing cost for stronger containment.

```text
  STRONGER ISOLATION / HIGHER CROSSING COST
                     ▲
  ┌──────────────────┴─────────────────────────────────┐
  │ Confidential VM (AMD SEV-SNP / Intel TDX)  [Ch 17] │
  │ CPU-encrypted RAM + attestation; host is untrusted │
  ├────────────────────────────────────────────────────┤
  │ Hardware VM / MicroVM (KVM + Firecracker)  [Ch 17] │
  │ Own guest kernel; crossing = VM exit (~1k cycles)  │
  ├────────────────────────────────────────────────────┤
  │ Container (Namespaces + Cgroups + Caps + seccomp   │
  │ + LSMs) — shared host kernel; 1 bug can escape     │
  ├────────────────────────────────────────────────────┤
  │ Process (Own mm_struct address space + UID/GID)    │
  │ Crossing = IPC: ~213 ns (shm) to ~14 µs (loopback) │
  ├────────────────────────────────────────────────────┤
  │ Thread (Shared memory, zero hardware boundary)     │
  │ Crossing = pointer read (~0 ns, ~0 isolation)      │
  ├────────────────────────────────────────────────────┤
  │ ROOT OF TRUST: UEFI Secure Boot → TPM 2.0 PCRs     │
  │ → UKI + dm-verity → Verified Linux Kernel          │
  └──────────────────┬─────────────────────────────────┘
                     ▼
  CHEAPER CROSSING / WEAKER ISOLATION
```

A thread boundary costs nothing and protects nothing: one wild pointer corrupts every peer. A process boundary buys a hardware-enforced virtual address space at the price of Inter-Process Communication (IPC). Containers layer name isolation (namespaces) and permission reduction (capabilities, `seccomp`, Linux Security Modules) around processes while still sharing one kernel. Hardware virtualization and confidential compute — covered next in [Chapter 17](17-virtualization-microvms-and-confidential-compute.md) — move the kernel itself outside the wall.

---

## 3. How It Actually Works

### 3.1 Boot: Building & Proving the First Wall

Every wall in user space assumes the kernel underneath is authentic. Boot builds and cryptographically proves that assumption before PID 1 ever executes.

```text
  Power On (CPU Reset Vector → SPI Flash)
     │
     ▼
  UEFI Firmware (SEC → PEI → DXE → BDS)
  Builds E820 memory map & ACPI tables (SRAT, MADT)
     │  Verify signature (PK → KEK → db / dbx)
     ▼
  EFI System Partition (ESP, FAT32 at /boot/efi)
  └─ shim.efi (Microsoft 3rd-party CA + distro/MOK key)
     │  Verify next stage + extend TPM PCRs
     ▼
  Unified Kernel Image (UKI) or GRUB 2 / systemd-boot
  └─ UKI fuses kernel + initramfs + cmdline in 1 .efi
     │  Measured into TPM PCR 11
     ▼
  Linux Kernel (start_kernel → unpack initramfs tmpfs)
     │
     ▼
  /init in initramfs (storage drivers, LUKS, dm-verity)
     │  switch_root → exec /sbin/init
     ▼
  PID 1: systemd (parallel unit graph + cgroup v2)
```

**Firmware handoff matters to performance.** Unified Extensible Firmware Interface (**UEFI**) firmware runs four phases — Security (SEC), Pre-EFI Initialization (PEI, which trains DRAM), Driver Execution Environment (DXE), and Boot Device Selection (BDS). It hands Linux three vital tables: the E820/EFI memory map (seeding the buddy allocator), SMBIOS hardware inventory, and Advanced Configuration and Power Interface (**ACPI**) tables. In particular, the System Resource Affinity Table (**SRAT**) defines Non-Uniform Memory Access (**NUMA**) node distances ([Chapter 04](../01-hardware-and-memory/04-allocators-fragmentation-and-numa.md)); enabling "Node Interleaving" in BIOS collapses SRAT into one node and silently turns `numactl` pinning into a no-op.

**UEFI Secure Boot vs. TPM 2.0 Measured Boot.** Secure Boot enforces a signature chain using four firmware variables: Platform Key (**PK**, root of trust), Key Exchange Key (**KEK**, authorizes updates), allowed database (**`db`**), and revocation list (**`dbx`**). Because OEM boards ship with Microsoft keys in `db`, Linux distros boot via `shim.efi` (signed by Microsoft's third-party UEFI Certificate Authority), which verifies the next stage against the distro key or user-enrolled Machine Owner Keys (**MOK**). Note that Microsoft's 2011-generation Secure Boot certificates rolled over in mid-2026 to 2023-generation certificates, requiring `fwupd`/LVFS `db`/`KEK` firmware updates alongside re-signed shims across Linux fleets.

Secure Boot is only a *yes/no execution gate* — it cannot prove to a remote verifier *which* binary ran. **Measured Boot** uses a hardware Trusted Platform Module (**TPM 2.0**) holding tamper-evident Platform Configuration Registers (**PCRs** `0..15`). Software cannot overwrite a PCR; it can only *extend* it via a one-way chain:

```text
  PCR_new = SHA256(PCR_old || measurement)
```

Because extension is order-sensitive and irreversible until reboot, final PCR values uniquely fingerprint the exact boot path (`PCR 0–1`: firmware; `PCR 2–3`: option ROMs; `PCR 4–5`: bootloader & GPT; `PCR 7`: Secure Boot policy; `PCR 11`: UKI kernel + initrd + cmdline). **Sealing** binds LUKS disk-encryption keys to expected PCRs (`systemd-cryptenroll --tpm2-device=auto`) — modern `systemd` further pins sealed secrets to the TPM Storage Root Key (SRK) against bus interposers, verifies the TPM Endorsement Key (EK), supports SHA-384/512 banks, and hardens TPM PINs with Argon2id.

**Why Unified Kernel Images (UKIs) are replacing GRUB 2.** Classic GRUB parses an *unsigned* `grub.cfg` at runtime; an attacker who appends `init=/bin/sh` bypasses intent while Secure Boot stays green. A **UKI** packs the kernel, `initramfs`, kernel command line, and `systemd-stub` into one signed PE/COFF `.efi` binary measured cleanly into `PCR 11` (supporting safe multi-profile recovery that never auto-boots non-default profiles):

| Property | GRUB 2 Chain | UKI + `systemd-boot` |
| :--- | :--- | :--- |
| **Signed scope** | Bootloader only | Kernel + initrd + cmdline |
| **Cmdline mutable?** | Yes (`grub.cfg`) | No (inside PE signature) |
| **TPM measurement** | Split across PCRs | Single hash in `PCR 11` |
| **A/B rollback** | Config menu entries | Two `.efi` files |

**Runtime rootfs integrity (`dm-verity` & IMA).** Booting a verified kernel is incomplete if root filesystem blocks can be mutated on disk. **`dm-verity`** (Device-Mapper Verity) mounts read-only root images backed by a cryptographic Merkle tree whose root hash is embedded inside the signed UKI/initramfs; every 4 KiB block read is verified on the fly, returning an I/O error on corruption. For mutable filesystems, Linux Integrity Measurement Architecture (**IMA**) hashes executed binaries and configs on load, extending `PCR 10` (and optionally enforcing signatures via IMA-appraisal).

**`initramfs`, PID 1 (`systemd`), and boot-budget math.** The `initramfs` (a compressed `cpio` unpacked into `tmpfs`) solves the chicken-and-egg cycle where storage drivers and LUKS unlock tools live on the unmounted root disk; `/init` mounts root and calls `switch_root` into `/sbin/init`. As PID 1, `systemd` tracks every daemon via cgroup v2, separates ordering (`After=`) from dependency (`Requires=`), offers socket activation (pre-binding listening sockets so services start lazily), and supports `RestartRandomizedDelaySec=` jitter plus `ActivatingConcurrencyMax=` startup bulkheads.

To cut slow node boots, measure the four phases first:

```text
  firmware  8.10 s  (DRAM training, PXE, option ROMs)
  loader    0.30 s  (EFI stub / bootloader)
  kernel    1.20 s  (device probing, initcalls)
  userspace 4.40 s  (systemd critical-chain)
  ────────────────
  total    14.00 s

  kexec_saving = firmware + loader = 8.40 s (60% cut)
```

Optimize only units on `systemd-analyze critical-chain` (a slow off-path unit costs zero wall time). For rapid fleet kernel patching, `kexec` boots a new kernel directly from the running one, deleting `firmware + loader` entirely — at the cost of skipping hardware re-init and bypassing TPM measured boot.

---

### 3.2 IPC: Pricing Every Boundary Crossing

Threads share one `mm_struct` (virtual address space and page tables — [Chapter 05](../02-kernel-and-concurrency/05-tasks-clone-fork-and-containers.md)). Crossing a process boundary hits a hardware-enforced memory wall, and every IPC mechanism reduces to one cost formula:

```text
  cost ≈ (syscalls × syscall_cost)
       + (copies × bytes × copy_cost)
       + wakeup_cost
```

- **Syscalls:** `write` + `read` requires two kernel transitions (~100 ns+ each with speculative mitigations; [Chapter 06](../02-kernel-and-concurrency/06-syscalls-interrupts-and-context-switches.md)).
- **Copies:** Kernel-buffered IPC copies bytes user → kernel → user (2 copies); shared memory does 0.
- **Wakeup:** Waking a sleeping peer triggers scheduler queueing and often an Inter-Processor Interrupt (IPI) across cores — usually the largest, noisiest term ([Chapter 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)).

**Worked Latency Ladder (`ipc-bench` reference ratios).** Inverting ping-pong throughput (`per_msg = 1 ÷ msg/s`) on a modest desktop baseline (Intel i5-4590S; treat **ratios** as the signal and re-measure on pinned cores) exposes the ~213 ns to ~40 µs spectrum:

```text
  ZeroMQ / TCP : 1 ÷    24,901 msg/s ≈ 40.2 µs
  Loopback TCP : 1 ÷    70,221 msg/s ≈ 14.2 µs
  Unix Socket  : 1 ÷   130,372 msg/s ≈  7.67 µs (1.9× TCP)
  Pipe         : 1 ÷   162,441 msg/s ≈  6.16 µs
  POSIX mqueue : 1 ÷   232,253 msg/s ≈  4.31 µs
  Shared Mem   : 1 ÷ 4,702,557 msg/s ≈ 213 ns  (36× UDS!)
```

Notice two scaling facts: moving from 100 B to 1 KB barely changes UDS throughput (`130k → 128k msg/s`) because fixed syscall + wakeup overhead dominates, whereas shared memory drops nearly 3× (`4.7M → 1.7M msg/s`) because with fixed overhead gone, you are measuring raw `memcpy`. Also beware benchmark noise: in unpinned runs, named FIFOs sometimes beat anonymous pipes by ~60% despite sharing the exact same kernel buffer — proof that unpinned scheduling luck can dwarf real kernel differences.

| Mechanism | 100 B Cost | Copies / FD Pass | Best Production Fit |
| :--- | :--- | :--- | :--- |
| **Shared Mem** | ~213 ns–1 µs | 0 copies / No | HFT rings, Aeron, Postgres |
| **Pipe / FIFO** | ~4–6 µs | 2 (0 w/`splice`) | Streaming, log pipelines |
| **Unix Socket** | ~7.7 µs | 2 / **Yes** | Local DBs, CRI, Envoy |
| **Loopback TCP** | ~14–40 µs | 2 / No | Cross-host compatibility |

**Mechanism superpowers worth knowing:**

- **Shared memory (`shm_open` vs. `memfd_create`):** POSIX `shm_open` backs mappings with `/dev/shm` (`tmpfs`). Modern Linux prefers **`memfd_create()`** — an anonymous, nameless memory FD passed over a UDS via `SCM_RIGHTS`. It leaks no filesystem path and supports seals (`F_SEAL_SHRINK`, `F_SEAL_WRITE`) so a malicious sender cannot truncate the buffer mid-read (`SIGBUS`). Back large rings with huge pages (`MAP_HUGETLB`) to prevent Translation Lookaside Buffer (TLB) thrashing ([Chapter 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md)).
- **The wakeup endgame:** Shared memory zeroes syscalls and copies, but now *you* own wakeups, acquire/release memory ordering ([Chapter 08](../02-kernel-and-concurrency/08-memory-models-barriers-and-futexes.md)), and cache-line padding against false sharing ([Chapter 02](../01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)). Pick your wakeup strategy deliberately:

| Wakeup Strategy | Latency | Operational Trade-Off |
| :--- | :--- | :--- |
| **Busy-spin** | ~100–300 ns | Burns one full CPU core |
| **Spin → `futex`** | ns hot / µs cold | Best default (`PROCESS_SHARED`) |
| **`eventfd` + `epoll`** | Few µs | Clean event-loop / `io_uring` fit |
| **`sched_yield()`** | Unpredictable | Almost always the wrong choice |

- **Pipes (`pipe2`) & zero-copy `splice`:** Default 64 KiB kernel ring (`F_SETPIPE_SZ` tunable). Writes ≤ `PIPE_BUF` (4096 B) are atomic. `splice()` / `vmsplice()` flip page references between a pipe and another FD with zero user copies.
- **Unix Domain Sockets (`AF_UNIX`):** Strips out IP routing, TCP checksums, sequence numbers, and congestion control (~2× faster than `127.0.0.1`). Adds three unique capabilities: **`SCM_RIGHTS`** (passing live open file descriptors across processes — powering systemd socket activation and privilege-separated helpers), **`SO_PEERCRED`** (kernel-authenticated peer PID/UID/GID), and **`SOCK_SEQPACKET`** (reliable, ordered, message-framed — eliminating brittle length-prefix parsing over `SOCK_STREAM`).
- **Specialized primitives:** POSIX message queues (`mq_open`) add priority ordering; **`signalfd`** turns async signals into readable FDs (escaping async-signal-safety bugs); **`pidfd_open()`** + `pidfd_send_signal()` / `pidfd_getfd()` eliminate PID-reuse races; **`process_vm_readv()`** copies directly from another process's address space in one syscall (under `CAP_SYS_PTRACE` or matching UID).

---

### 3.3 Security Primitives: Shrinking the Wall from Inside

Classic Unix offered two extremes: omnipotent UID 0 (`root`) or unprivileged user. Modern Linux inserts five **conjunctive** gates on every syscall — every gate must say yes, and no higher gate can override a denial below.

```text
  Process invokes syscall(nr, arg0..arg5)
     │
     ▼
  1. seccomp-BPF (cBPF on nr + arch + scalar regs)
     └─ Runs FIRST before any kernel object lookup
     ▼
  2. Namespaces (which mount / PID / net / user view?)
     ▼
  3. DAC (classic UID / GID / rwx mode bits)
     ▼
  4. POSIX Capabilities (fine-grained root bitmask)
     ▼
  5. Stacked LSM Hooks (SELinux / AppArmor / Landlock
     / BPF-LSM — Mandatory Access Control vetoes)
     │
     ▼
  Execute Kernel Operation
```

**POSIX Capabilities.** Root power is sliced into 41 bits (`0..40`, up to `CAP_CHECKPOINT_RESTORE` on Linux 6.12 / 6.18 / 7.x; check `/proc/sys/kernel/cap_last_cap`). Each task holds five capability sets: **Permitted** (max ceiling), **Effective** (actively checked), **Inheritable** (legacy), **Bounding** (irreversible drop-only ceiling for self and children), and **Ambient** (preserves non-root caps across `execve`). Pair dropped bounding sets with **`PR_SET_NO_NEW_PRIVS`** (`NoNewPrivileges=yes`), a one-way ratchet blocking `setuid` escalation and permitting unprivileged `seccomp`/Landlock installation.

| Capability | Grants | Risk |
| :--- | :--- | :--- |
| `CAP_NET_BIND_SERVICE` | Bind ports < 1024 | Low |
| `CAP_NET_RAW` | Raw / packet sockets | Medium |
| `CAP_BPF` / `CAP_PERFMON` | Load eBPF / run `perf` | Medium |
| `CAP_SYS_PTRACE` | Inspect other processes | High |
| `CAP_DAC_OVERRIDE` | Bypass file mode checks | Root-like |
| `CAP_SYS_ADMIN` | `mount`, namespaces, ~30 ops | **Is root** |

**`seccomp-BPF`.** Attaches a classic Berkeley Packet Filter (cBPF) program executed on every syscall entry, returning `SECCOMP_RET_ALLOW`, `ERRNO`, `KILL_PROCESS`, `TRAP` (delivers `SIGSYS`, used by gVisor), `USER_NOTIF` (delegates decision + FD injection to a userspace broker), or `LOG`. Filters stack irreversibly (most restrictive wins). Docker/containerd's default profile (`RuntimeDefault` in Kubernetes) blocks ~44 risky syscalls — including `kexec_load`, `bpf`, `ptrace`, `open_by_handle_at`, and `io_uring_setup` — slashing kernel CVE exposure.

**Why `seccomp` cannot filter file paths.** The filter inspects only CPU registers, never user-space memory. Dereferencing a path pointer like `openat(fd, ptr, ...)` would trigger a **Time-of-Check to Time-of-Use (TOCTOU)** race: a second thread in the same address space could swap the string at `ptr` between `seccomp` validation and the kernel's actual `copy_from_user()`. Always pair filters with `SystemCallArchitectures=native` to close the classic 32-bit syscall-table numbering bypass.

**LSMs: SELinux, AppArmor & BPF-LSM.** Mandatory Access Control (**MAC**) enforces policy that even a hijacked root process cannot relax. Multiple LSMs stack via `/sys/kernel/security/lsm`:

| Dimension | SELinux | AppArmor |
| :--- | :--- | :--- |
| **Targets** | Inode `xattr` labels | File pathnames |
| **Hard-link safety** | Immune (inode-bound) | Vulnerable to aliasing |
| **Policy UX** | Steep (`audit2allow`) | Readable text profiles |
| **Default Distros** | RHEL, Fedora, Android | Ubuntu, Debian, SUSE |

Since Linux 5.7, **BPF-LSM** lets operators attach verified eBPF programs directly to LSM hooks for dynamic, cluster-wide enforcement (powering Cilium Tetragon; [Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)). Combine LSMs with **User Namespaces** ([Chapter 05](../02-kernel-and-concurrency/05-tasks-clone-fork-and-containers.md)) so container UID 0 maps to an unprivileged host UID.

---

### 3.4 Landlock: Unprivileged Self-Sandboxing

SELinux and AppArmor require root administrators to author host policies. **Landlock** is a stackable, unprivileged LSM designed for *application developers*: a service loads its config and TLS keys at startup, then irreversibly drops its own filesystem, network, and device access with zero root privileges in three syscalls:

```text
  1. fd = landlock_create_ruleset(handled_rights)
  2. landlock_add_rule(fd, path / port / dev rule)
  3. landlock_restrict_self(fd, flags)  // 1-way ratchet
```

Anything inside `handled_rights` not explicitly allowed is denied. Across Linux 6.12 / 6.18 / 7.3 LTS and 7.4 mainline, Landlock's ABI has expanded steadily:

| ABI | Kernel | Key Capability Added |
| :--- | :--- | :--- |
| **1–3** | 5.13–6.2 | Filesystem ops, `FS_REFER`, `FS_TRUNCATE` |
| **4** | 6.7 | TCP `BIND` and `CONNECT` port rules |
| **5** | 6.10 | `FS_IOCTL_DEV` (device `ioctl` filtering) |
| **6** | 6.12 | Abstract Unix socket & signal scoping |
| **7** | 6.15 | Audit and logging telemetry flags |
| **8+** | 7.0+ | `RESTRICT_SELF_TSYNC` + Unix path / UDP |

**`RESTRICT_SELF_TSYNC`** is the milestone that unlocks managed runtimes: before it, `landlock_restrict_self()` applied only to the calling thread, forcing JVM, Go, and Tokio apps (whose runtimes spawn threads before `main()`) to sandbox awkwardly or miss threads. Atomic thread-group enforcement makes Landlock practical for everyday backend services.

Never hardcode kernel version checks; query the running ABI at startup via `landlock_create_ruleset(NULL, 0, LANDLOCK_CREATE_RULESET_VERSION)` and degrade gracefully. Landlock complements `seccomp` (paths/ports/ioctls vs. raw syscalls) rather than replacing it.

---

## 4. In Production & Live Inspection

**Real-world grounding across production stacks:**

- **Aeron IPC & Chronicle Queue (Java):** Memory-mapped lock-free rings in `/dev/shm` with a busy-spinning media driver achieve ~200 ns cross-JVM handoffs. Contrast this with Kafka's millisecond-scale durable replicated log — neither is "better"; they buy completely different guarantees.
- **PostgreSQL, Redis & Container Runtimes:** Configuring colocated Postgres (`host=/var/run/postgresql`) or Redis (`unixsocket`) cuts local hop latency ~2× for free. Dockerd, containerd, and Kubernetes CRI speak gRPC over UDS and authenticate callers via `SO_PEERCRED` — which is why mounting `/var/run/docker.sock` inside a pod hands it host root.
- **Service Meshes (Envoy/Linkerd):** Sidecars terminating traffic over loopback TCP pay the ~14 µs tax twice per hop; modern meshes offload same-node pod traffic via eBPF socket redirection ([Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)).
- **Chrome, Firecracker & Immutable Cloud OSes:** Firecracker's `jailer` stacks cgroups, namespaces, dropped capabilities, `seccomp`, and Landlock around the VMM itself. Bottlerocket, Flatcar, Talos, and Android pair UEFI Secure Boot + UKI + TPM PCR sealing + `dm-verity` for tamper-proof nodes.

**Hardening a service with `systemd`:**

```ini
[Service]
User=app
NoNewPrivileges=yes
CapabilityBoundingSet=CAP_NET_BIND_SERVICE
AmbientCapabilities=CAP_NET_BIND_SERVICE
ProtectSystem=strict
ReadWritePaths=/var/lib/app
PrivateTmp=yes
PrivateDevices=yes
ProtectKernelTunables=yes
ProtectKernelModules=yes
ProtectControlGroups=yes
RestrictNamespaces=yes
LockPersonality=yes
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX
SystemCallFilter=@system-service
SystemCallArchitectures=native
# MemoryDenyWriteExecute=yes  # Breaks JVM/V8 JIT!
```

**Live Linux inspection commands:**

```bash
# 1. Verify Secure Boot, TPM PCRs, and dm-verity
mokutil --sb-state
tpm2_pcrread sha256:0,7,11
dmsetup status

# 2. Profile boot critical path
systemd-analyze
systemd-analyze critical-chain

# 3. Inspect active UDS sockets and /dev/shm usage
ss -xp
ls -lh /dev/shm && df -h /dev/shm

# 4. Inspect process caps, seccomp, LSMs & unit score
capsh --print
getpcaps <pid>
grep -E 'Seccomp|NoNewPrivs|Cap' /proc/<pid>/status
cat /sys/kernel/security/lsm
systemd-analyze security <unit>.service
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **The `CAP_SYS_ADMIN` trap:** Docs asking for `--cap-add=SYS_ADMIN` are asking for host root. Split out narrow capabilities (`CAP_BPF`, `CAP_PERFMON`, `CAP_NET_BIND_SERVICE`) or isolate the workload in a microVM ([Chapter 17](17-virtualization-microvms-and-confidential-compute.md)).
- **`MemoryDenyWriteExecute=yes` breaks JITs:** Forbidding `W+X` pages kills shellcode — and instantly crashes JVM, V8, and PyPy Just-In-Time (JIT) compilers. Drop it for JIT workloads and compensate with strict `SystemCallFilter` + Landlock (`RESTRICT_SELF_TSYNC`).
- **Docker's 64 MiB `/dev/shm` ceiling:** Containers default to a tiny 64 MiB `/dev/shm` mount. Aeron rings, Postgres parallel queries, and headless Chrome crash with `SIGBUS` or `ENOSPC` under load — size it explicitly via `--shm-size` or a Kubernetes memory-backed `emptyDir`.
- **Loopback TCP tax for local hops:** Routing colocated database or sidecar traffic over `127.0.0.1` burns ~2× latency in TCP state machines. Switch to UDS (`SOCK_SEQPACKET` for framed protocols) or eBPF sockmap.
- **Sealing TPM keys to `PCR 7` alone:** `PCR 7` only proves "some Microsoft-signed EFI binary booted." Always seal disk keys to a signed UKI's `PCR 11` (with `SRK` pinning).
- **When NOT to reach for shared memory:** Shared memory buys ~213 ns handoffs only if you are willing to maintain acquire/release fences, cache-line padding, crash recovery of half-written rings, and a dedicated spinning core. Unless profiling proves syscall + wakeup overhead dominates your latency budget, default to UDS (`SOCK_SEQPACKET`).

---

## 6. 60-Second Cheat Sheet

- **One ladder, two axes:** Every isolation boundary trades attacker work against nanoseconds per crossing — price both explicitly in design reviews.
- **Secure Boot vs. Measured Boot:** Secure Boot is a signature gate (`PK → KEK → db/dbx → shim`); TPM Measured Boot hashes each stage (`PCR_new = SHA256(PCR_old || m)`) so disks unseal and verifiers trust exact images.
- **UKI + `dm-verity`:** Fuse kernel + initramfs + cmdline into one signed UKI (`PCR 11`) to kill unsigned `grub.cfg` tampering, and verify read-only rootfs blocks via `dm-verity` Merkle trees.
- **Fast reboots:** Measure all four boot phases (`systemd-analyze`), optimize only the `critical-chain`, and use `kexec` to skip firmware + loader when measured boot is not required.
- **IPC cost hierarchy:** Shared memory (`memfd_create` + SPSC ring, ~213 ns, 0 copies) < Pipe/FIFO (~4–6 µs, `splice` zero-copy) < UDS (~7.7 µs, `SCM_RIGHTS` FD passing + `SO_PEERCRED` + `SOCK_SEQPACKET`) < Loopback TCP (~14–40 µs).
- **Conjunctive syscall gates:** `seccomp-BPF` runs *first* (registers only — never paths due to TOCTOU), followed by namespaces, DAC, POSIX capabilities (`NoNewPrivileges` + dropped bounding set, never `CAP_SYS_ADMIN`), and stacked LSMs.
- **LSM split:** SELinux labels inodes (hard-link-safe), AppArmor matches paths (easier policy), BPF-LSM enables dynamic cluster rules, and **Landlock** lets unprivileged apps self-sandbox files, TCP ports, and device `ioctl`s atomically across threads (`RESTRICT_SELF_TSYNC`).

**Previous:** [15. Kernel Bypass: DPDK, AF_XDP & SPDK](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [17. Virtualization, MicroVMs & Confidential Compute](17-virtualization-microvms-and-confidential-compute.md)
