# OS Fundamentals & Linux Internals (Late 2026)

← [0-to-100-eng](../README.md)

22 concise, diagram-first chapters building Linux from the silicon up — cache lines, virtual memory, `task_struct`, Earliest Eligible Virtual Deadline First (EEVDF) scheduling, memory models, storage, networking, `io_uring`, eBPF, kernel bypass, tracing, and low-latency tuning.

> **Core identity:** `latency = work + interference`. Your profiler shows the first term; your p99.9 tail lives in the second. Every chapter takes ~12–15 minutes in one sitting, is formatted for both GitHub Mobile and Desktop, and targets modern production Linux (**6.12 / 6.18 / 7.3 LTS** and **7.4 mainline**, **JDK 25 LTS / JDK 27**).

```text
  ┌───────────────────────────────────────────────────┐
  │ 06. Low-Latency, Labs & Drills  (Ch 19-22)        │
  ├───────────────────────────────────────────────────┤
  │ 05. Isolation, Time & Tracing   (Ch 16-18)        │
  ├───────────────────────────────────────────────────┤
  │ 04. eBPF & Kernel Bypass        (Ch 14-15)        │
  ├───────────────────────────────────────────────────┤
  │ 03. Storage & Networking        (Ch 10-13)        │
  ├───────────────────────────────────────────────────┤
  │ 02. Kernel & Concurrency        (Ch 05-09)        │
  ├───────────────────────────────────────────────────┤
  │ 01. Hardware & Memory Floor     (Ch 01-04)        │
  └───────────────────────────────────────────────────┘
```

| Goal | Reading Path |
| :--- | :--- |
| Full Mastery | `01` → `22` |
| Debug Service Tail Latency | `01` → `07` → `11` → `12` → `18` → `20` |
| Senior Systems Interviews | `01` → `02` → `03` → `05` → `06` → `08` → `12` → `22` |
| Low-Latency / HFT Track | `02` → `08` → `09` → `15` → `19` → `20` |

---

### 01. Hardware & Memory Floor
- [01. The OS Mental Model & Cost Ladder](01-hardware-and-memory/01-os-mental-model-and-cost-ladder.md)
- [02. CPU Caches, Coherence & Data Layout](01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)
- [03. Virtual Memory, TLB & Paging](01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md)
- [04. Memory Allocators, Fragmentation & NUMA](01-hardware-and-memory/04-allocators-fragmentation-and-numa.md)

### 02. Kernel & Concurrency
- [05. Tasks, clone/fork, COW & Containers](02-kernel-and-concurrency/05-tasks-clone-fork-and-containers.md)
- [06. Syscalls, Interrupts & Context Switches](02-kernel-and-concurrency/06-syscalls-interrupts-and-context-switches.md)
- [07. CPU Scheduling: EEVDF, Cgroups & Isolation](02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)
- [08. Memory Models, Barriers & Futexes](02-kernel-and-concurrency/08-memory-models-barriers-and-futexes.md)
- [09. Lock-Free Programming, RCU & Ring Buffers](02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md)

### 03. Storage & Networking
- [10. Storage, Page Cache, NVMe & Filesystems](03-storage-and-networking/10-storage-page-cache-nvme-and-filesystems.md)
- [11. Network RX/TX Path, NAPI & Packet Steering](03-storage-and-networking/11-network-rx-tx-path-napi-and-steering.md)
- [12. Sockets, epoll, TCP Tuning & C10M](03-storage-and-networking/12-sockets-epoll-tcp-tuning-and-c10m.md)
- [13. io_uring & Modern Async I/O](03-storage-and-networking/13-io-uring-and-modern-async-io.md)

### 04. eBPF & Kernel Bypass
- [14. eBPF, XDP & Kernel Observability](04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)
- [15. Kernel Bypass: DPDK, AF_XDP & SPDK](04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md)

### 05. Isolation, Time & Tracing
- [16. Boot, IPC & Linux Security Primitives](05-isolation-time-and-tracing/16-boot-ipc-and-linux-security-primitives.md)
- [17. Virtualization, MicroVMs & Confidential Compute](05-isolation-time-and-tracing/17-virtualization-microvms-and-confidential-compute.md)
- [18. Time, Clocks (TSC/vDSO/PTP) & Tracing](05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md)

### 06. Low-Latency, Labs & Drills
- [19. HFT Networking: Wire to Trade](06-low-latency-labs-and-drills/19-hft-networking-wire-to-trade.md)
- [20. The Low-Latency Tuning Playbook](06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md)
- [21. Hands-On Measurement Labs](06-low-latency-labs-and-drills/21-hands-on-measurement-labs.md)
- [22. Senior Systems Interview Drills](06-low-latency-labs-and-drills/22-senior-systems-interview-drills.md)
