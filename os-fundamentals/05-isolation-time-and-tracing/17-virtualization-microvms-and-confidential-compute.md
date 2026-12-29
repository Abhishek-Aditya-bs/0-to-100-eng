[← OS Fundamentals Index](../README.md) · Chapter 17 of 22 · Track: Isolation, Time & Tracing

# 17. Virtualization, MicroVMs & Confidential Compute

> **Every isolation boundary is a trade between attacker work and crossing cost.** Containers harden a *shared* Linux kernel; hardware virtualization puts a second kernel behind silicon walls; confidential computing encrypts RAM inside the CPU so even the cloud operator sits outside your trust boundary.

Target baseline: modern production Linux (**6.12 / 6.18 / 7.3 LTS** and **7.4 mainline**), **JDK 25 LTS / JDK 27**.

---

## 1. The Engineering Problem

Linux containers—namespaces, control groups (cgroups), capabilities, `seccomp`, and Landlock—are formidable guardrails ([Chapter 05](../02-kernel-and-concurrency/05-tasks-clone-fork-and-containers.md), [Chapter 16](16-boot-ipc-and-linux-security-primitives.md)). Yet every container on a Kubernetes node shares **one Linux kernel**: ~30 million lines of Ring 0 code behind 300+ system calls and a steady stream of privilege-escalation CVEs.

That shared-kernel trade makes total sense for your own first-party microservices. It collapses the moment you execute **untrusted code**: multi-tenant serverless functions (AWS Lambda), AI agent code-execution sandboxes (E2B), CI runners, or customer plugins. One kernel exploit lets a hostile tenant read every neighbor's memory.

Worse, regulated finance, healthcare, and enterprise AI workloads face an inverted threat model: *what if the host hypervisor or cloud operator itself is compromised?* Standard Virtual Machines (VMs) protect tenants from each other, not from a host admin who owns Ring 0 and can dump host Dynamic Random-Access Memory (DRAM).

Solving both problems requires two progressively stronger hardware walls—and pricing every cycle they charge at runtime:

- **Hardware virtualization & MicroVMs:** Give each tenant its own kernel behind CPU-enforced boundaries while deleting legacy emulation so boot time and RAM overhead rival containers.
- **Confidential computing:** Encrypt guest memory and CPU registers in silicon, and prove the exact launched image cryptographically before releasing any secret.

---

## 2. The Mental Model in One Picture

Read this isolation ladder top-to-bottom. Each tier shrinks the shared Trusted Computing Base (TCB) and changes what traps on every syscall or I/O crossing.

```text
  [1] CONTAINER (runc / crun + seccomp / Landlock)
      App ─► syscall (~100 ns) ─► SHARED Host Kernel
      Shared: host kernel, page cache, device drivers
      Trap:   app syscall enters host Ring 0 directly

  [2] USERSPACE KERNEL (gVisor / runsc)
      App ─► SIGSYS/KVM trap ─► Go Sentry ─► Host Kernel
      Shared: tiny filtered subset of host syscalls
      Trap:   every app syscall intercepted in userspace

  [3] MICROVM / KVM (Firecracker / Kata Containers)
      App ─► Guest Kernel ─► VMEXIT (~1,000 cyc) ─► KVM
      Shared: CPU hardware + KVM + minimal virtio VMM
      Trap:   app syscalls stay native; I/O exits to host

  [4] CONFIDENTIAL VM (AMD SEV-SNP / Intel TDX)
      App ─► Guest Kernel (AES-encrypted RAM)
              └─► SEAM / Secure Processor ─► Host KVM
      Shared: NOTHING in plaintext (host is UNTRUSTED)
      Trap:   sanitized VMEXIT + SWIOTLB bounce buffers
```

**The design-review rule:** Never ask "is it secure?" Ask *which kernel answers the attacker's syscalls*, *who can read plaintext DRAM*, and *how many crossings per second your workload triggers*.

---

## 3. How It Actually Works

### 3.1 Hardware Virtualization, KVM & VMEXIT Mechanics

Early x86 silicon was not classically virtualizable: several privileged instructions failed silently instead of trapping outside Ring 0, forcing slow binary translation or modified guest kernels. Modern CPUs fixed this with Intel Virtualization Technology (**VT-x**) and AMD Virtualization (**AMD-V**), which add an orthogonal privilege dimension: **VMX root** mode (hypervisor) and **VMX non-root** mode (guest). On ARM64 servers such as AWS Graviton, the dedicated **Exception Level 2 (`EL2`)** hypervisor mode provides the same hardware split.

Inside VMX non-root mode, the guest kernel runs in its own Ring 0 at native speed. Guest syscalls (`read`, `futex`, `epoll_wait`) never leave guest mode. Only sensitive operations—privileged control-register writes, Memory-Mapped I/O (MMIO) to emulated devices, legacy port I/O, external Interrupt Requests (IRQs), or `HLT`—trigger a hardware **VMEXIT**.

On a VMEXIT, the CPU atomically saves guest register state into an in-memory control block—the **Virtual Machine Control Structure (VMCS)** on Intel or **Virtual Machine Control Block (VMCB)** on AMD—loads host state, and hands control to the hypervisor with a reason code. Resuming the guest is a **VMENTRY**. One round-trip exit costs **~500–2,000 cycles** directly, plus indirect L1/L2 cache and branch-predictor eviction.

**Kernel-based Virtual Machine (KVM)** turns Linux itself into a Type-1-speed hypervisor exposed via `/dev/kvm`. Each guest virtual CPU (vCPU) is an ordinary Linux `task_struct` thread looping on `ioctl(KVM_RUN)`, and guest RAM is an ordinary `mmap()` in the userspace Virtual Machine Monitor (VMM) process (QEMU, Firecracker, or Cloud Hypervisor):

```text
  VMM Process (Firecracker / QEMU / Cloud Hypervisor)
   │
   ├─ fd  = open("/dev/kvm")
   ├─ vm  = ioctl(fd, KVM_CREATE_VM)
   ├─ ioctl(vm, KVM_SET_USER_MEMORY_REGION, mmap_ram)
   ├─ cpu = ioctl(vm, KVM_CREATE_VCPU)  // 1 thread/vCPU
   │
   └─ loop:
        ioctl(cpu, KVM_RUN)  ──► VMENTRY (guest native)
        ◄── VMEXIT (reason) ───  privileged op / MMIO
        switch (run->exit_reason):
          KVM_EXIT_MMIO: emulate device register
          KVM_EXIT_IO:   handle legacy port I/O
          KVM_EXIT_HLT:  park vCPU thread until IRQ
```

Because guest RAM is a standard `mmap` and each vCPU is a standard thread, every Linux mechanism works unmodified: `madvise(MADV_HUGEPAGE)` backs guest RAM with huge pages, `userfaultfd` drives live migration and snapshot demand paging, `MADV_DONTNEED` reclaims ballooned memory, and `sched_setaffinity` + cgroups pin vCPUs cleanly ([Chapter 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)).

**Worked exit-storm math:** Suppose one VMEXIT round-trip costs `1,200 cycles` on a `3.0 GHz` core (`400 ns`). An emulated network card triggering `6` MMIO exits per packet at `250,000 pkt/s` generates `1.5M exits/s`:

```text
  exit_tax = 1,500,000 exits/s × 400 ns = 0.60 s/s (60%)
```

Sixty percent of the core vanishes purely into hypervisor transitions before your application parses a single byte.

| Exit Cause | Rough Cost | Primary Fix |
| :--- | :--- | :--- |
| EPT/NPT page fault | 2,000+ cycles | Pre-fault RAM, 2 MiB huge pages |
| Emulated MMIO / Port I/O | 1,000–3,000+ cyc | Replace with `virtio` / delete |
| Interrupt injection | 500–1,000 cycles | APICv / AVIC posted interrupts |
| Timer read (`RDTSC`) | ~0 if passed thru | Never trap TSC ([Ch 18](18-time-clocks-tsc-vdso-and-ptp-tracing.md)) |

**Virtualization tuning is exit elimination.** Every technique below exists to keep the CPU inside VMX non-root mode.

### 3.2 Two-Dimensional Page Tables (EPT / NPT) & VPID

Without hardware memory virtualization, every guest page-table write forced a VMEXIT so the hypervisor could sync software shadow page tables. Intel **Extended Page Tables (EPT)** and AMD **Nested Page Tables (NPT)** move two-dimensional translation into the Memory Management Unit (MMU):

`Host Physical = EPT( Guest Page Table( Guest Virtual ) )`

The guest maps a Guest Virtual Address (GVA) to a Guest Physical Address (GPA), and the hardware walks the hypervisor's EPT/NPT to map every GPA to a Host Physical Address (HPA)—with zero VMEXITs.

The bill is **2D Translation Lookaside Buffer (TLB) miss amplification** ([Chapter 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md)). To walk a 4-level guest page table on a cold miss, the hardware must translate *each* of the 4 guest table pointers through the 4-level host EPT, read each guest entry, and finally translate the resulting leaf GPA through the 4-level host EPT:

```text
  4-Level Guest Walk × 4-Level Host EPT (cold TLB miss)

  Guest level   Host EPT walk   Guest read
  ───────────   ─────────────   ──────────
  gPML4 GPA ──► 4 EPT reads ──► 1 read
  gPDPT GPA ──► 4 EPT reads ──► 1 read
  gPD   GPA ──► 4 EPT reads ──► 1 read
  gPT   GPA ──► 4 EPT reads ──► 1 read
  Leaf  GPA ──► 4 EPT reads ──► (final HPA)
  ─────────────────────────────────────────
  Total = (4 × 4) + 4 + 4 = 24 memory reads!
```

On bare metal, a cold 4-level walk costs **4** dependent reads. Inside a VM with 4 KiB pages on both sides, the worst case is `(L_g + 1) × (L_h + 1) − 1 = 5 × 5 − 1 = 24` reads. Backing *both* host RAM and guest allocations with 2 MiB huge pages (3 levels each) drops the worst case to `4 × 4 − 1 = 15`, and 1 GiB pages drop it to `8`—while slashing miss frequency dramatically.

Early VT-x flushed the entire TLB on every VMEXIT/VMENTRY so host and guest entries could not collide. Modern CPUs tag entries with a **Virtual Processor ID (VPID)** on Intel or **Address Space ID (ASID)** on AMD, keeping guest and host translations resident across exits without a cold TLB storm.

### 3.3 Virtual I/O: From Emulated NICs to virtio, vhost & SR-IOV

Emulating a physical PCI Network Interface Card (NIC) like an Intel `e1000` means every guest register write triggers an MMIO VMEXIT into userspace QEMU. Because the guest kernel *knows* it is virtualized, **`virtio`** replaces hardware imitation with paravirtualized shared-memory rings (**virtqueues**—classic split rings or cache-friendlier packed rings) allocated inside guest RAM:

```text
  Guest Kernel (virtio)          Host (VMM / vhost)
  ─────────────────────          ──────────────────
  1. Enqueue descriptors +
     buf ptrs in shared ring
  2. Ring 1 doorbell (exit) ───► 3. Drain whole batch
                                    from guest RAM
  5. Reap completed work    ◄─── 4. Fill Used ring +
     (IRQ suppressed if hot)        1 coalesced IRQ
```

One doorbell exit now amortizes an entire batch of packets or storage blocks. Production stacks then climb an offload ladder that removes userspace, the host kernel, and finally software emulation:

| Layer | Datapath Location | Exits / Batch | Live Migration |
| :--- | :--- | :--- | :--- |
| Emulated `e1000` | Userspace VMM | Many per pkt | Yes |
| `virtio` | Userspace VMM | ~1 per batch | Yes |
| `vhost-net`/`blk` | Host kernel thread | ~1 (no VMM) | Yes |
| `vhost-user` | DPDK / SPDK daemon | ~0 (polled) | Yes |
| `vDPA` | NIC silicon (`virtio`) | ~0 (HW DMA) | Yes |
| SR-IOV + VFIO | Guest owns PCI VF | ~0 (direct) | Complex / No |

- **`vhost-net` / `vhost-blk`:** Processes virtqueues inside a host kernel thread, eliminating userspace VMM exits on the data plane.
- **`vhost-user`:** Hands the virtqueue to an external poll-mode daemon such as Data Plane Development Kit (DPDK) or Storage Performance Development Kit (SPDK) ([Chapter 15](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md)), driving exits near zero under load.
- **Single Root I/O Virtualization (SR-IOV) + Virtual Function I/O (VFIO):** Slices one physical NIC into hardware Virtual Functions (VFs) and assigns a VF directly to the guest via the I/O Memory Management Unit (IOMMU) for near bare-metal latency—at the cost of tying the VM to physical silicon and complicating live migration.
- **`vDPA` (virtio DataPath Acceleration):** Gives you both: the NIC speaks the `virtio` ring format in silicon for direct DMA while falling back cleanly to software during live migration.
- **`virtiofs`:** Exposes host directories to a guest via FUSE over virtqueues, with an optional Direct Access (DAX) window mapping host page cache directly into the guest to avoid double caching container layers.

### 3.4 The Isolation Spectrum: Containers, gVisor, Firecracker & Kata

Four mainstream runtimes span the isolation-versus-overhead spectrum:

- **Containers (`runc` / `crun` + `seccomp` / Landlock):** ~0% syscall tax, ~20 ms startup, ~MiB overhead, shared host kernel. Ideal for trusted first-party microservices.
- **gVisor (`runsc` + Sentry):** Replaces the host syscall surface with a memory-safe **Go userspace kernel (Sentry)** implementing its own virtual filesystem, page tables, and network stack (`netstack`), issuing only a tiny filtered subset of host syscalls. Its default **Systrap** platform intercepts app syscalls via `SECCOMP_RET_TRAP` (`SIGSYS`); its **KVM** platform uses VT-x directly on bare metal (replacing legacy `ptrace`). Pure CPU and mapped-memory compute run natively, while syscall-heavy or VFS-heavy workloads pay **2×–10× overhead** (e.g., tight Redis loops or tiny static file reads). Powers Google Cloud Run and GKE Sandbox, with major focus on GPU/CUDA and RDMA proxying for untrusted AI workloads.
- **Firecracker MicroVMs:** A stripped Rust VMM built by AWS so hardware-isolated VMs achieve container-like density. It drops BIOS, PCI, USB, and graphics—keeping only five devices (`virtio-net`, `virtio-block`, `virtio-vsock`, serial console, minimal reset controller). Published figures: **<125 ms** cold boot, **<5 MiB** VMM RAM overhead, and up to **150 microVMs/sec/host**—powering AWS Lambda (15 trillion+ monthly invocations), AWS Fargate, Fly.io, and E2B AI sandboxes. Its **`jailer`** sandboxes the VMM process itself, stacking host-level isolation underneath KVM:

```text
  Untrusted Tenant Code
    └─► Guest Kernel (own Ring 0)
          └─► KVM / VT-x Silicon Wall
                └─► Firecracker Rust VMM (5 devices)
                      └─► jailer (chroot + cgroups +
                          namespaces + seccomp + Landlock)
                            └─► Host Linux Kernel
```

Firecracker snapshots also turn cold starts into fast `mmap` restores, paired with a **`VMClock`** device so restored guests know monotonic and wall clocks jumped ([Chapter 18](18-time-clocks-tsc-vdso-and-ptp-tracing.md)).

- **Kata Containers & Cloud Hypervisor:** Implements the Kubernetes Container Runtime Interface (CRI) and Open Container Initiative (OCI) spec by wrapping each pod transparently in a lightweight microVM (Cloud Hypervisor, Dragonball, QEMU, or Firecracker) using `virtiofs`—zero manifest changes, with growing Confidential Containers and GPU/NVSwitch passthrough via `IOMMUFD`.

| Boundary | Boot / RAM | Syscall / I/O Tax | Best Fit |
| :--- | :--- | :--- | :--- |
| Container (shared kernel) | ~20 ms / ~MiB | ~0% (native) | Trusted internal services |
| gVisor (Go Sentry) | ~100 ms / ~20 MiB | 2×–10× syscall/VFS | Cloud Run, GPU AI sandboxes |
| MicroVM (Firecracker/Kata) | <125 ms / ~5 MiB | Native syscalls; VMEXIT I/O | Lambda, Fly.io, untrusted code |
| Confidential VM (SNP/TDX) | Seconds / +RAM | +SWIOTLB & exit tax | Regulated data, untrusted host |

**Practical substitution guide (what to avoid vs pick):**

| Instead of... | Consider... | Why |
| :--- | :--- | :--- |
| Emulated `e1000` NIC | `virtio-net` + `vhost` | Orders of magnitude fewer exits |
| Raw SR-IOV passthrough | `vDPA` | Hardware DMA + live migration |
| Full QEMU for serverless | Firecracker / Cloud HV | <5 MiB vs 100s of MiB RAM |
| Container for untrusted | MicroVM or gVisor | Kernel CVE ≠ instant host escape |
| Nested KVM in cloud VM | Bare-metal host | Nested VMEXITs compound severely |

### 3.5 Confidential Computing: Removing the Cloud Operator

Even a microVM trusts the host kernel, hypervisor, firmware, and datacenter operator. Confidential computing inverts the threat model so **everything outside the guest is untrusted**, blocking a compromised KVM host, rogue cloud admin, or DRAM cold-boot snooping:

```text
  ┌────────── GUEST TRUST BOUNDARY ───────────────┐
  │ App + Guest Kernel                            │
  │ RAM AES-encrypted by CPU memory controller    │
  │ Registers protected (VMSA / TDX SEAM)         │
  └──────────────────────┬────────────────────────┘
                         ▲ signed hardware quote
  ┌──────────────────────┴────────────────────────┐
  │ Host KVM, Host OS, Firmware, Cloud Admin      │
  │ === UNTRUSTED (sees ciphertext only) ===      │
  └───────────────────────────────────────────────┘
```

Three silicon architectures dominate production and emerging fleets:

| Architecture | Isolation Unit | Enforcer | Integrity Mechanism |
| :--- | :--- | :--- | :--- |
| AMD SEV-SNP | Encrypted VM (ASID) | AMD Secure Processor | Reverse Map Table (`RMP`) + `VMSA` |
| Intel TDX | Trust Domain | CPU `SEAM` module | `MKTME` + Secure EPT |
| Arm CCA | Realm | Realm Mgmt Monitor | Fourth "Realm" world (`Islet`) |

- **AMD Secure Encrypted Virtualization – Secure Nested Paging (SEV-SNP):** Uses per-VM AES keys in the memory controller plus a hardware **Reverse Map Table (RMP)** tracking host physical page ownership (blocking host replay, aliasing, and remapping attacks) and encrypted register save areas (**VM Save Area, `VMSA`**).
- **Intel Trust Domain Extensions (TDX):** Runs an Intel-signed **Secure Arbitration Mode (SEAM)** module underneath the hypervisor to manage Trust Domains, encrypt DRAM via **Multi-Key Total Memory Encryption (MKTME)**, and enforce **Secure EPT** so KVM cannot corrupt guest page mappings.

**Encryption without attestation is theatre.** Encrypting RAM inside a VM proves nothing if a hostile host swapped in a backdoored kernel. **Remote Hardware Attestation** verifies the workload before any secret is released:

```text
  1. Verifier sends fresh random nonce ──► Guest VM
  2. Guest requests CPU-signed quote covering launch
     measurement (firmware + kernel + rootfs) + nonce
  3. Guest returns signed hardware quote ──► Verifier
  4. Verifier checks:
     [a] AMD/Intel silicon certificate chain valid?
     [b] Firmware TCB not on revocation list?
     [c] Measurement == expected immutable image hash?
     [d] Nonce matches (blocks quote replay)?
  5. Only on PASS ──► KMS releases decryption keys
```

Secrets release to an *attested image*, not a host or IAM role. Open frameworks like the Confidential Computing Consortium's **Veraison** standardize verification across vendors.

**The honest overhead bill:**

```text
  Encrypted Guest RAM (private key)
    │  1. Guest copies + decrypts I/O payload
    ▼
  Shared Unencrypted SWIOTLB Bounce Buffer
    │  2. Untrusted host / NIC / NVMe performs DMA
    ▼
  Host virtio Backend / Physical Device
```

- **SWIOTLB bounce buffers:** NICs and NVMe drives sit outside the encrypted boundary and cannot DMA directly into encrypted RAM. Every I/O buffer must copy through an unencrypted shared **Software I/O Translation Lookaside Buffer (SWIOTLB)** bounce buffer—paying an extra copy plus encrypt/decrypt bandwidth.
- **Heavier VMEXITs:** Exits scrub registers and transit TDX SEAM or SEV-SNP firmware checks.
- **No host overcommit or introspection:** Kernel Same-page Merging (KSM), transparent host memory sharing, standard live migration, and host-side `kdump` crash dumps break or are heavily restricted. You traded the operator's ability to debug you for their inability to read you.
- **Confidential GPU Compute:** NVIDIA H100 and Blackwell Confidential Computing modes encrypt PCIe/NVLink CPU-to-GPU links and isolate GPU High Bandwidth Memory (HBM) from the host—extending a TDX or SEV-SNP boundary onto the accelerator for regulated AI inference.

---

## 4. In Production & Live Inspection

**Where these boundaries run at scale:**
- **AWS Lambda, Fargate, Fly.io & E2B:** Firecracker microVMs (`virtio-net`/`block`/`vsock` + `jailer` + `seccomp`/Landlock) running thousands of isolated tenants per bare-metal server with snapshot restore.
- **Google Cloud Run & GKE Sandbox:** gVisor (`runsc` + Systrap) isolating multi-tenant HTTP and GPU AI containers without requiring bare-metal nested virtualization.
- **Public Cloud Confidential VMs:** Mainstream across GCP (AMD SEV-SNP on N2D; Intel TDX on C3/C4; Confidential H100 GPUs on A3 High), AWS EC2 (SEV-SNP), and Azure (SEV-SNP & TDX), plus Kubernetes Confidential Containers via Kata.

**Live inspection commands on Linux:**

```bash
# 1. Verify hardware virt extensions (VT-x / AMD-V)
egrep -c '(vmx|svm)' /proc/cpuinfo
lsmod | grep kvm

# 2. Detect hypervisor / container layer inside a guest
systemd-detect-virt

# 3. Snapshot KVM VMEXIT counters on a host
kvm_stat -1

# 4. Live-rank VMEXIT causes & cycle cost with perf
sudo perf kvm --guest stat live

# 5. Inspect SEV-SNP, TDX, and virtio boot status
dmesg | grep -Ei 'sev|tdx|virtio'

# 6. List libvirt VMs or query a Firecracker socket
virsh list --all
curl --unix-socket /tmp/fc.sock \
  http://localhost/machine-config
```

In `kvm_stat -1`, rising `mmio_exits`, `io_exits`, or `ept_violation` reveals emulated devices or page faults thrashing the core. In `dmesg`, verify `SEV-SNP` or `tdx: Guest detected` when auditing confidential instances.

**Fast production triage map:**

| Symptom | First Command | Likely Root Cause |
| :--- | :--- | :--- |
| High p99, low guest CPU | `mpstat 1` (check `%st`) | Host CPU steal (noisy neighbor) |
| High sys% / sluggish I/O | `perf kvm --guest stat` | MMIO or EPT VMEXIT storm |
| 5× drop after gVisor move | Profile syscall rate | Chatty VFS/syscall cliff in Sentry |
| Slow I/O in TDX / SEV-SNP | `dmesg \| grep swiotlb` | SWIOTLB bounce-buffer pressure |

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **CPU Steal Time (`%st`) in noisy clouds:** Inside a VM, `top` or `mpstat 1` can report abundant idle CPU while p99 latency spikes—check `%st`. High steal time means your vCPU thread was runnable while the host scheduled another tenant on the physical core. Fix: move to dedicated/bare-metal hosts or pin vCPUs with reserved host capacity.
- **EPT / NPT hugepage mismatch:** Enabling Transparent Huge Pages (THP) only inside the guest while the host backs RAM with fragmented 4 KiB pages (or vice versa) still incurs deep 2D page walks. Align 2 MiB `hugetlbfs` or `MADV_HUGEPAGE` on *both* host and guest and pre-fault guest memory at startup.
- **The gVisor syscall cliff:** Moving a chatty workload—small Redis commands, unbuffered logging, or tiny static file reads—onto gVisor causes a 2×–10× latency cliff because every syscall traps into Sentry. Batch writes in userspace, or run syscall-heavy untrusted workloads in a Firecracker microVM where guest syscalls stay native.
- **Attestation Time-of-Check to Time-of-Use (TOCTOU):** Validating a quote only at boot while letting unsigned containers or scripts pull code later breaks the trust chain. Bind fresh nonces to every KMS key fetch, verify vendor TCB revocation lists, and chain boot measurements to an immutable `dm-verity` rootfs or Unified Kernel Image (UKI) ([Chapter 16](16-boot-ipc-and-linux-security-primitives.md)).
- **Nested virtualization & snapshot clock drift:** Running KVM inside a cloud VM compounds VMEXITs severely—flatten onto bare metal. Restoring a Firecracker snapshot without `VMClock` breaks monotonic timers and TLS lifetimes ([Chapter 18](18-time-clocks-tsc-vdso-and-ptp-tracing.md)).
- **When NOT to over-optimize:** Do not wrap trusted internal Spring Boot or Go microservices in TDX or gVisor "just in case." Hardened containers (`seccomp` + Landlock + minimal capabilities) win on density, observability, and zero SWIOTLB tax. Pay for microVMs or confidential compute only when the threat model genuinely demands it.

---

## 6. 60-Second Cheat Sheet

- **Hardware boundary:** Intel VT-x / AMD-V (`VMX non-root`) and ARM64 `EL2` run a guest kernel natively; privileged ops and MMIO trigger a **VMEXIT** (~500–2,000 cycles + cache eviction).
- **KVM architecture:** Linux *is* the hypervisor (`/dev/kvm`); each vCPU is a `task_struct` calling `ioctl(KVM_RUN)`, and guest RAM is an ordinary `mmap()`.
- **2D paging math:** EPT/NPT removes shadow-table exits, but a cold 4×4 TLB miss costs up to **24 memory reads** (`4×4 + 4 + 4`). Pair 2 MiB huge pages on both host and guest with `VPID`/`ASID`.
- **I/O offload ladder:** Never emulate `e1000` in production. Climb `virtio` (batched rings) → `vhost` (host kernel) → `vhost-user` (DPDK/SPDK) → `vDPA` (NIC silicon + live migration) → SR-IOV/VFIO.
- **Isolation ladder:** Containers = ~0% tax, shared kernel; gVisor = Go Sentry userspace kernel, 2×–10× syscall tax; Firecracker = <125 ms / <5 MiB Rust microVM (`jailer` + `seccomp` + Landlock); Kata = microVM-per-pod for Kubernetes.
- **Confidential compute:** AMD **SEV-SNP** (AES + RMP integrity + encrypted VMSA) and Intel **TDX** (SEAM module + MKTME + Secure EPT) exclude the host operator, enforced via **remote hardware attestation** before KMS key release.
- **Confidential bill & triage:** Expect SWIOTLB bounce-buffer copies on I/O, heavier exits, and no live migration/`kdump`. Triage slow VMs first with `mpstat 1` (`%st`), `kvm_stat -1`, and `perf kvm --guest stat live`.

---

**Previous:** [16. Boot, IPC & Linux Security Primitives](16-boot-ipc-and-linux-security-primitives.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [18. Time, Clocks (TSC/vDSO/PTP) & Tracing](18-time-clocks-tsc-vdso-and-ptp-tracing.md)
