[← OS Fundamentals Index](../README.md) · Chapter 03 of 22 · Track: Hardware & Memory Floor

# 03. Virtual Memory, TLB & Paging

> **Every pointer your process dereferences is an indirection tax.** The CPU caches *data* in L1/L2/L3 and caches *address translations* in a separate, tiny Translation Lookaside Buffer (TLB). Almost every memory-driven p99 cliff—a `fork()` stall, a compaction spike, or a sudden Out-Of-Memory (OOM) kill—is that translation cache or its backing page tables misbehaving.

Target baseline: modern production Linux (**6.12 / 6.18 / 7.3 LTS** and **7.4 mainline**), **JDK 25 LTS / JDK 27**.

---

## 1. The Engineering Problem

Without virtual memory, every pointer in your service would name a raw Dynamic Random-Access Memory (DRAM) address. Three guarantees that modern infrastructure relies on would collapse immediately:

- **Isolation:** Two Java Virtual Machines (JVMs) or Kubernetes pods on one host would share raw physical RAM. One stray out-of-bounds write would corrupt a neighbor's heap because no hardware boundary exists.
- **Placement freedom:** A 32 GiB heap would need 32 GiB of *contiguous* physical RAM. After hours of churn, external fragmentation would fail large allocations even with abundant free RAM.
- **Over-subscription & sharing:** Lazy allocation ("reserve 64 GiB, touch 2 GiB"), `fork()`-ing a 24 GiB Redis without copying 24 GiB, memory-mapping a 500 GiB file on a 64 GiB host, and sharing one copy of `libc` across containers all depend on indirection.

Virtual memory is fundamentally a **naming trick**. Think of a virtual address like a Kafka topic-partition name: producers address the logical partition, a metadata layer resolves it to a broker segment file, and clients cache that mapping. Here, the CPU's Memory Management Unit (MMU) resolves virtual pages to physical frames, and the TLB is the client-side metadata cache.

The bill: every load, store, and instruction fetch requires translation—billions of times per second. If translation costs even one extra DRAM access, you halve machine throughput.

---

## 2. The Mental Model in One Picture

```text
  CPU load [0x000055A3C9E42F18] (virtual address)
                       │
                       ▼
            ┌─────────────────────┐
            │     MMU / TLB       │  hit (~0 extra cyc)
            │ (cached mappings)   │───────────────────┐
            └──────────┬──────────┘                   │
                  miss │                              │
                       ▼                              │
            ┌─────────────────────┐                   │
            │ Hardware Page Walk  │ 1-4+ dependent    │
            │  (4 or 5 levels)    │ memory reads      │
            └──────────┬──────────┘                   │
          present?     │     not present / RO write?  │
          ┌────────────┴────────────┐                 │
          ▼                         ▼                 │
    Physical Frame             #PF exception          │
     Number (PFN)            (kernel fault handler)   │
          │                   minor / major / COW     │
          ▼                         │                 │
  ┌───────────────────┐    allocate, copy, or read    │
  │ phys = PFN|offset │◄── from cache/swap, retry ────┘
  └─────────┬─────────┘
            ▼
   L1d → L2 → L3 → DRAM (separate data cache path)
```

**Data caches and address caches are completely separate.** A `perf stat` profile can report a 98% L1d cache hit rate while your service burns 15% of its cycles walking page tables. Different hardware cache, different counter, different fix.

---

## 3. How It Actually Works

### 3.1 Multi-Level Page Tables, Address Walk & Layout

On x86-64 with 4 KiB pages and 4-level paging, the lower 48 bits of a virtual address split into four 9-bit table indexes and a 12-bit byte offset (`2¹² = 4,096` bytes). Each page table fits in one 4 KiB page and holds `4,096 ÷ 8 = 512` 8-byte entries (`2⁹ = 512`).

```text
  bits: 47   39 38   30 29   21 20   12 11     0
       ┌───────┬───────┬───────┬───────┬────────┐
       │ PML4  │ PDPT  │  PD   │  PT   │ offset │
       │ 9 bit │ 9 bit │ 9 bit │ 9 bit │ 12 bit │
       └───────┴───────┴───────┴───────┴────────┘
        512 ent 512 ent 512 ent 512 ent 4096 B
```

Intel and Linux use different names for the same 512-way radix trie levels — Page Map Level 4/5 (`PML4`/`PML5`) or Page Global Directory (`PGD`), Page Directory Pointer Table (`PDPT`) or Page Upper Directory (`PUD`), Page Directory (`PD`) or Page Middle Directory (`PMD`), and leaf Page Table (`PT` / `PTE`):

| Level | Intel | Linux | Leaf Coverage |
| :--- | :--- | :--- | :--- |
| 1st (5-lvl) | PML5 | PGD | 256 TiB (`LA57` only) |
| 2nd | PML4 | PGD / P4D | 512 GiB |
| 3rd | PDPT | PUD | 1 GiB (huge page) |
| 4th | PD | PMD | 2 MiB (huge page) |
| 5th (leaf) | PT | PTE | 4 KiB (base page) |

**Worked 4-level walk.** Take heap address `0x000055A3C9E42F18`. Strip the 16 sign-extension bits and mask 9-bit slices (`0x1FF` = 511):

```text
  PML4 = (VA >> 39) & 0x1FF = 171  (171 × 8 = 0x558)
  PDPT = (VA >> 30) & 0x1FF = 143  (143 × 8 = 0x478)
  PD   = (VA >> 21) & 0x1FF =  79  ( 79 × 8 = 0x278)
  PT   = (VA >> 12) & 0x1FF =  66  ( 66 × 8 = 0x210)
  off  =  VA        & 0xFFF = 0xF18 (3,864)
```

Control Register 3 (`CR3`, reloaded on context switch) holds the physical base of the top table. Each step depends on the previous read's result, so the CPU cannot pipeline them in parallel:

```text
  CR3 = 0x1A2B4000 (PML4 physical base)
   │ read [0x1A2B4000 + 0x558] → 0x27C10000 (P=1)
   ▼
   │ read [0x27C10000 + 0x478] → 0x31D45000 (P=1)
   ▼
   │ read [0x31D45000 + 0x278] → 0x4A907000 (P=1,PS=0)
   ▼
   │ read [0x4A907000 + 0x210] → PFN 0x89ABC (P,W,U,A)
   ▼
  phys addr = 0x89ABC000 | 0xF18 = 0x89ABCF18
```

Each 8-byte Page Table Entry (PTE) stores the Physical Frame Number plus hardware control bits: **P** (Present; `0` raises `#PF` for lazy alloc/swap), **W** (Writable; `0` + `P=1` drives Copy-on-Write), **U** (User vs kernel), **A** (Accessed; set by hardware, scanned by reclaim), **D** (Dirty; drives writeback), **PS** (Page Size; stops the walk at PUD/PMD for 1 GiB / 2 MiB huge pages), and **NX** (No-Execute).

**Page Walk Caches (PWC) & Virtualization.** CPUs cache interior trie nodes (PML4/PDPT/PD) in dedicated PWCs, so locality-friendly misses often need only 1 leaf read. Inside virtual machines using Intel Extended Page Tables (EPT) or AMD Nested Page Tables (NPT), however, each guest page-table level requires a host walk—turning a cold 4-level walk into up to **24 memory reads**. Huge pages pay their highest dividend inside VMs.

**5-level paging (`LA57`) & Canonical Layout.** Adding `PML5` (`P4D` in Linux) expands virtual space from 48 bits (256 TiB, ~128 TiB user) to 57 bits (128 PiB, ~64 PiB user, 4 PiB physical). Linux does *not* hand out addresses above bit 47 by default because Just-In-Time (JIT) runtimes pack metadata into high pointer bits; callers opt in via an `mmap` hint above 47 bits.

```text
  0x0000000000000000 ┐ User space        (~128 TiB)
  0x00007fffffffefff ┘
  0x0000800000000000 ┐ Non-canonical hole (~16 EiB)
  0xffff7fffffffffff ┘ (faults on dereference)
  0xffff888000000000 ┐ Direct map of RAM   (64 TiB)
  0xffffc87fffffffff ┘
  0xffffc90000000000 ┐ vmalloc / ioremap   (32 TiB)
  0xffffea0000000000 ┐ vmemmap (struct page, 1 TiB)
  0xffffffff80000000 ┐ Kernel text (512M) & modules
```

Kernel Address Space Layout Randomization (KASLR) shifts the kernel bases at boot, preserving order and sizes. The `vmemmap` array holds one descriptor (`struct page` / `struct folio`) per 4 KiB frame—consuming ~1.6% of total RAM. On 64-bit Arm (AWS Graviton), hardware splits user/kernel at bit 55 using two base registers (`TTBR0`/`TTBR1`), supports 4/16/64 KiB granules and 52-bit addresses, and is actively evolving toward 128-bit descriptors for wider physical address spaces.

### 3.2 TLB Hierarchy, Miss Cost & TLB Reach Math

Modern cores mirror the L1/L2 data cache split for translations:

```text
  ┌──────────────┐      ┌──────────────┐
  │   L1 iTLB    │      │   L1 dTLB    │  ~1 cycle
  │  (64 ents)   │      │  (96 ents)   │
  └──────┬───────┘      └──────┬───────┘
         └──────────┬──────────┘
                    ▼
           ┌─────────────────┐
           │ L2 Shared TLB   │  few cycles
           │ (STLB, ~4,096)  │
           └────────┬────────┘
                    ▼
           ┌─────────────────┐
           │ PWC + HW Walker │  → L1d / L2 / L3 / DRAM
           └─────────────────┘
```

Representative modern server capacities (e.g., AMD Zen 5): **96** L1 data TLB (dTLB) entries, **4,096** L2 dTLB entries, and **2,048** L2 instruction TLB (iTLB) entries (contemporary Intel Xeon cores sit in the same range).

**Walk cost math:** `walk_cost = levels_missed × mem_cost`, and `tax_per_access = miss_rate × walk_cost`. Assuming ~4 ns L2 hit and ~80 ns DDR5 DRAM access:

| Walk Scenario | DRAM Reads | Walk Cost | Tax @ 1% Miss |
| :--- | :--- | :--- | :--- |
| Warm PWC, leaf in L2 | 0 | ~4 ns | 0.04 ns/acc |
| Warm PWC, leaf in DRAM | 1 | ~80 ns | 0.80 ns/acc |
| Cold 4-level walk | 4 | ~320 ns | 3.20 ns/acc |
| Cold VM EPT/NPT walk | up to 24 | ~1,920 ns | 19.2 ns/acc |

At just a 1% cold miss rate, adding 3.2 ns to a ~1 ns L1d hit makes memory **4× slower** without a single data cache miss.

**TLB Reach Math (`tlb_reach = entries × page_size`).** Plugging in 4,096 L2 dTLB entries reveals why 4 KiB pages choke large heaps:

- **4 KiB pages:** `4,096 × 4 KiB = 16 MiB` of reach.
- **2 MiB huge pages:** `4,096 × 2 MiB = 8 GiB` of reach (512× larger).

*Worked example:* Consider an 8 GiB random-access in-memory hash index. With 4 KiB pages it spans `8 GiB ÷ 4 KiB = 2,097,152` pages, so a 4,096-entry TLB covers just **0.195%** of the index—nearly every lookup page-walks. With 2 MiB pages it spans **4,096 pages**, matching the entire L2 TLB capacity (an upper bound, since code/stack share the TLB and entries are set-associative, but moving from 0.2% to ~100% eliminates most walks).

**512× Page-Table Shrinkage.** Every mapped leaf needs an 8-byte PTE (`pte_bytes = working_set ÷ page_size × 8`, or `working_set ÷ 512` for 4 KiB pages):

| Working Set | 4 KiB Page Tables | 2 MiB Page Tables |
| :--- | :--- | :--- |
| 24 GiB (Redis) | 48 MiB | 96 KiB |
| 128 GiB (JVM) | 256 MiB | 512 KiB |
| 512 GiB (DB) | 1 GiB | 2 MiB |

Smaller page tables stay hot in L2/L3 and make `fork()` and process teardown dramatically faster.

### 3.3 Huge Pages: Explicit HugeTLB, THP & mTHP

Linux delivers huge pages through three evolving controls:

| Feature | HugeTLB | Classic THP | mTHP (Modern) |
| :--- | :--- | :--- | :--- |
| Allocation | Fixed pool | Dynamic 2M | Dynamic 16K–2M |
| Failure mode | Hard fail | 4K fallback | Smaller order |
| Compaction | Never | Can stall | Much lower risk |
| Swappable? | No (pinned) | Splits first | Splits/swaps |

**Explicit HugeTLB.** Admins pre-reserve a pinned pool at boot (`hugepagesz=2M hugepages=512`) or runtime (`vm.nr_hugepages`), consumed via `mmap(..., MAP_HUGETLB)` or `hugetlbfs`. Pool pages are never split, compacted, or swapped—ideal for databases, Data Plane Development Kit (DPDK) packet engines, and VMs. Inspect pool accounting in `/proc/meminfo`: `HugePages_Total`, `HugePages_Free`, `HugePages_Rsvd` (promised to a mapping, not yet faulted), `HugePages_Surp` (surplus above `nr_hugepages`), and `Hugetlb` (total KiB across all sizes). Gigantic 1 GiB pages require boot reservation or the Contiguous Memory Allocator (CMA), and support `demote` into 512 × 2 MiB pages. Enable HugeTLB vmemmap Optimization (HVO, `hugetlb_free_vmemmap=on`) to free redundant `struct page` descriptors and reclaim ~1.6% of RAM on VM hosts.

**Transparent Huge Pages (THP).** Controlled globally via `/sys/kernel/mm/transparent_hugepage/enabled` (`always`, `madvise`, `never`), THP hands out 2 MiB pages automatically or via the `khugepaged` background daemon. The dangerous knob is `defrag`: setting `defrag=always` allows a page fault to run synchronous memory **compaction** (physically relocating pages to build a 2 MiB hole), stalling requests for milliseconds. Use `defrag=defer+madvise` or `madvise`. Keep `shrink_underused` enabled and tune `khugepaged/max_ptes_none` if sparse allocations inflate Resident Set Size (RSS). For zero runtime jitter, load your index at startup and invoke synchronous `madvise(p, n, MADV_COLLAPSE)` (works regardless of global sysfs settings).

**Multi-Size THP (mTHP).** On Linux 6.12 / 6.18 / 7.3 LTS and 7.4 mainline, mTHP is mature and integrated into core VM with `khugepaged` background collapse support and per-order sysfs controls (`16K`, `32K`, `64K`, `128K`, `256K`, `512K`, `2M` under `hugepages-<size>kB/`). Instead of an all-or-nothing 2 MiB cliff that causes memory bloat and compaction stalls, mTHP folds intermediate contiguous blocks—especially potent on ARM64, where 16 contiguous 4 KiB pages (64 KiB) fold into a single TLB entry via the hardware contiguous bit. Per-size counters under `stats/` (`anon_fault_alloc`, `anon_fault_fallback`, `collapse_alloc`) expose immediately if THP is wasting effort.

### 3.4 Page Faults, mmap, COW & the Page Cache

A page fault (`#PF`) is normal kernel plumbing, not an error—unless the address falls outside any Virtual Memory Area (VMA), which raises `SIGSEGV`.

```text
  PTE not present (or write to W=0) → kernel #PF
    ├── No VMA covers addr      → SIGSEGV (fatal)
    ├── VMA OK, page in RAM     → Minor (~0.5-2 us)
    ├── VMA OK, write to RO COW → Copy page + remap
    └── VMA OK, on disk / swap  → Major (50 us-10 ms)
```

| Fault Type | Trigger | Typical Cost |
| :--- | :--- | :--- |
| Minor | Anon first touch, cache hit, COW | ~0.5–2 µs |
| Major | Must read from NVMe/disk/swap | 50 µs – 10 ms |
| Invalid | Unmapped VMA / bad permission | Fatal (`SIGSEGV`) |

**Worked fault-cost example.** A request doing 200 cache-hit memory accesses takes ~200 ns. Add 5 minor faults (`5 × 1,000 ns`) → **5,200 ns (26× slower)**. Add just 1 Non-Volatile Memory Express (NVMe) major fault (60 µs) → **65,200 ns (326× slower)**. Touching a fresh 1 GiB heap in 4 KiB pages triggers `262,144` minor faults (~260 ms of cold-start latency)—which is why `-XX:+AlwaysPreTouch` and `mmap(..., MAP_POPULATE)` move faults to startup.

**VMAs, `mmap`, and the Page Cache.** The kernel tracks contiguous ranges as VMAs, capped by `vm.max_map_count` (default **65,530**—exceeded by Elasticsearch and ClickHouse segments, returning `ENOMEM` despite free RAM). Both `read()` and `mmap()` share the same kernel page cache (increasingly managed in multi-page `struct folio` batches to reduce TLB and LRU overhead; see [Chapter 10](../03-storage-and-networking/10-storage-page-cache-nvme-and-filesystems.md)). `mmap` skips the copy into user buffers, but every untouched page silently faults and cannot be made asynchronous—driving modern storage engines toward explicit async I/O ([Chapter 13](../03-storage-and-networking/13-io-uring-and-modern-async-io.md)).

Useful `madvise` hints: `MADV_WILLNEED` (readahead), `MADV_COLD` / `MADV_PAGEOUT` (proactive reclaim), `MADV_DONTNEED` (drops pages—**zeroes** private anonymous memory!), and `MADV_FREE` (lazy drop under pressure; keeps RSS looking high until reclaimed). Latency-critical engines pin RAM with `mlockall(MCL_CURRENT | MCL_FUTURE)` or `mlock2(..., MLOCK_ONFAULT)` (needs `CAP_IPC_LOCK` or raised `RLIMIT_MEMLOCK`) to eliminate steady-state faults completely.

**Copy-on-Write (COW) Mechanics.** `fork()` duplicates only the page tables—not data—and clears the `W` bit (`W=0`) on shared PTEs:

```text
  after fork:    parent PTE ──┐ (W=0)
                              ├──► frame 0x89ABC
                 child  PTE ──┘ (W=0)
  parent writes: #PF (VMA allows write, PTE has W=0)
                 → alloc 0x91DEF → memcpy page → W=1
```

Each write triggers a minor fault plus a page copy: **4 KiB** normally, or **2 MiB** under THP—a 512× write-amplification cliff.

### 3.5 Memory Pressure, Shootdowns & NUMA Preview

**Overcommit (`vm.overcommit_memory`).** Mode `0` (default heuristic) rejects absurd requests; mode `1` always overcommits (needed by Redis `fork()`); mode `2` enforces a strict cap:

```text
  CommitLimit = swap + (overcommit_ratio% × RAM)
```

With default `vm.overcommit_ratio=50`, mode `2` trades sudden OOM kills for deterministic `ENOMEM` errors. Watch `CommitLimit` vs `Committed_AS` in `/proc/meminfo`.

**Swap, `zswap`/`zram`, Reclaim & OOM.** `vm.swappiness` (default **60**, range **0–200**; >100 favors swapping anonymous pages over dropping file cache) and `vm.page-cluster` (default **3** → `2³ = 8` pages per swap-in; set `0` for random NVMe swap) govern reclaim. Rather than hitting disk immediately, **`zswap`** compresses evicted anonymous pages into a RAM pool (`zsmalloc`) before evicting cold entries to disk, while **`zram`** provides a compressed RAM swap block device:

```text
  cold anon page ──► compress ──► zswap (RAM/zsmalloc)
                                    │          │
                   decompress (us) ◄┘          ▼ LRU evict
                    (minor fault)        swap device (ms)
```

Tune `zswap` via `/sys/module/zswap/parameters/` (`enabled`, `compressor`, `max_pool_percent`, `accept_threshold_percent`, `shrinker_enabled`) and control per-cgroup writeback via `memory.zswap.writeback`. Because `zswap` also stores same-value-filled pages (like freshly zeroed JVM pages) as tiny patterns, memory overflow degrades smoothly on CPU instead of falling off a storage I/O cliff.

Modern reclaim uses **Multi-Generational LRU (MGLRU)** (`/sys/kernel/mm/lru_gen/enabled`) to batch-scan hardware `A` bits into hot/cold generations, cutting `kswapd` CPU. Operators also deploy the in-kernel Data Access Monitor (DAMON/DAMOS) and emerging eBPF memory-management hooks ([Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)) for proactive cold-page harvesting. When reclaim fails, the OOM killer scores tasks (tuned via `oom_score_adj`, `-1000` = unkillable) or terminates a container hitting cgroup v2 `memory.max`. Always set `memory.high` below `memory.max` for a throttled warning zone, and alert on Pressure Stall Information (PSI) in `/proc/pressure/memory` (`some avg10` > a few percent signals thrashing long before exit code `137`).

**Multi-Core TLB Shootdowns, PCID & KPTI.** Hardware keeps data caches coherent, *not* TLBs. Unmapping a page (`munmap`, `mprotect`, `MADV_DONTNEED`, THP split) forces the kernel to send Inter-Processor Interrupts (IPIs) to every core running the process:

```text
  core 0: munmap(p, 4096)
    ├── IPI ──► core 7  (trap, INVLPG, ack)
    ├── IPI ──► core 23 (trap, INVLPG, ack)
    └── waits for all acks before returning
```

This is why aggressive `munmap` in one thread spikes p99 latency on unrelated threads. Hardware tagging—x86 **Process-Context Identifiers (PCID)** plus `INVPCID`, and ARM64 **Address Space Identifiers (ASID)** plus hardware-broadcast `TLBI`—lets multiple processes share the TLB without full flushes on context switches. **Kernel Page-Table Isolation (KPTI)** mitigates Meltdown by maintaining separate user/kernel page tables, paying an extra 4 KiB top-level table plus a ~100-cycle `CR3` switch on every syscall (and losing kernel global entries)—making syscall batching (`io_uring`) even more valuable.

**Non-Uniform Memory Access (NUMA) Preview.** On multi-socket servers, page tables themselves live in DRAM, so a page walk can cross an inter-socket interconnect. Huge page pools are per-node (`/sys/devices/system/node/node0/hugepages/`), and Linux's default **first-touch** policy allocates a frame on the node of the thread that first *writes* it—meaning single-threaded startup pre-touching pins an entire multi-socket heap onto Node 0. Full NUMA and allocator mechanics follow in [Chapter 04](04-allocators-fragmentation-and-numa.md).

---

## 4. In Production & Live Inspection

**Real-world grounding:**
- **Google TCMalloc (Temeraire):** Designing the allocator around 2 MiB alignment delivered **+7.7% requests/sec**, **−2.4% RAM**, **−6% TLB stalls**, and **−26% fragmentation** fleet-wide.
- **PostgreSQL:** Set `huge_pages = on` (not default `try`, which silently falls back to 4 KiB if the pool shrinks after a reboot) and verify `SHOW huge_pages_status`.
- **Redis:** Disable THP (`never`) and set `vm.overcommit_memory=1`. During `BGSAVE`, `fork()` copies 48 MiB of page tables for a 24 GiB instance, and THP turns every single-key mutation into a 2 MiB COW copy storm.
- **JVM (JDK 25 / 27):** Both `-XX:+UseLargePages` (HugeTLB) and `-XX:+UseTransparentHugePages` are **off by default**. For fixed heaps, pair `-Xms=-Xmx`, `-XX:+UseLargePages`, and `-XX:+AlwaysPreTouch` (with Kubernetes `hugepages-2Mi` limits).
- **Kafka & Kubernetes:** Kafka leans heavily on `mmap` and the page cache (watch `vm.max_map_count`); K8s exit code `137` (`128 + SIGKILL`) should be confirmed via cgroup `memory.events` (`oom_kill`) and PSI before raising limits blindly.

**Live inspection commands:**

```bash
# 1. Measure TLB misses (verify vendor events first)
perf list | grep -i tlb
perf stat -e dTLB-load-misses,iTLB-load-misses -p $PID

# 2. Honest process memory (Pss, THP, Swap) & faults
cat /proc/$PID/smaps_rollup
ps -o pid,min_flt,maj_flt -p $PID

# 3. Check THP/mTHP status, fallbacks & page tables
cat /sys/kernel/mm/transparent_hugepage/enabled
cat /sys/kernel/mm/transparent_hugepage/defrag
grep -E 'thp_fault|pgmajfault' /proc/vmstat
grep -E 'PageTables|Huge|Commit' /proc/meminfo

# 4. Check live swap, memory stalls & cgroup OOMs
vmstat 1
cat /proc/pressure/memory
cat /sys/fs/cgroup/<pod>/memory.events
```

| Symptom / Question | Exact Command / Path |
| :--- | :--- |
| Walk cycles (Intel) | `perf stat -e dtlb_load_misses.walk_active` |
| Which map faults? | `perf trace -F maj -p $PID` |
| VMA layout & sizes | `pmap -X $PID` or `/proc/$PID/maps` |
| Per-order mTHP stats | `.../transparent_hugepage/hugepages-*kB/stats/` |
| Hot working set | `/sys/kernel/debug/lru_gen` or DAMON |

**One-minute latency triage:** Run `vmstat 1` first—any non-zero `si`/`so` means active swap. Next check `/proc/pressure/memory` (`some avg10` > a few % means reclaim thrashing). Third, run `perf stat` for 60 s: if `dTLB-load-misses` exceeds ~1% of loads, test mTHP or explicit huge pages.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Why did 4 KiB radix page tables survive 50 years over segmentation (external fragmentation), flat address spaces (no isolation), inverted page tables (poor hash cacheability), software-managed TLBs (trap cost), and universal 64 KiB pages (internal fragmentation)? Because a radix trie is **cacheable at three levels simultaneously**: TLB entries, interior PWCs, and normal L1/L2/L3 caches. mTHP adds adaptive page sizes without paying 64 KiB fragmentation everywhere.

**Production gotchas & triage:**
- **`defrag=always` latency cliffs:** Synchronous compaction freezes plain array writes. Use `madvise` or `defer+madvise`, plus `MADV_COLLAPSE` at startup, or adopt smaller mTHP orders (`64K`/`128K`).
- **`fork()` + THP amplification:** Never run fork-snapshotting stores (Redis) with THP `always`; COW multiplies copy volume 512×.
- **The `MADV_DONTNEED` vs `MADV_FREE` trap:** `MADV_DONTNEED` wipes private anonymous pages to zeroes; `MADV_FREE` defers reclaim so RSS stays high, triggering false "memory leak" alerts.
- **`vm.max_map_count` `ENOMEM`:** Free RAM + failing `mmap` usually means hitting the 65,530 VMA cap.
- **Shootdown storms:** Allocators that eagerly `munmap` freed regions on 96-core hosts trade minor RSS savings for cross-core IPI stalls.

**When *not* to over-optimize:** If your hot working set is under 16 MiB (already fits in L2 dTLB with 4 KiB pages), your `dTLB-load-misses` ratio is well below 1%, or your workload allocates sparse, short-lived buffers, huge pages add operational complexity and RAM waste for zero measurable win.

---

## 6. 60-Second Cheat Sheet

- **Two separate caches:** L1d/L2/L3 cache *data*; the TLB caches *address translations*. High L1d hit rate does not rule out page-walk stalls.
- **Walk cost:** 4-level x86-64 walks take up to 4 dependent reads (5 with `LA57`, up to **24** nested reads under VM EPT/NPT).
- **Three numbers to memorize:** ~4,096 L2 dTLB entries = **16 MiB** reach @ 4 KiB vs **8 GiB** @ 2 MiB; 4 KiB page tables consume **1/512** of working-set RAM; a major fault costs **10⁴–10⁵×** a cache hit.
- **Huge page rule:** Use **HugeTLB** (+ HVO) for fixed, deterministic pools (DBs, VMs, `-Xms=-Xmx` JVMs); use **mTHP** (`madvise` + `MADV_COLLAPSE`) for dynamic heaps; disable THP for `fork()`-heavy stores like Redis.
- **Memory pressure:** `zswap` converts swap I/O cliffs into CPU compression; set cgroup `memory.high` below `memory.max` and alert on `/proc/pressure/memory` (PSI) before exit `137`.
- **Multi-core tax:** `munmap`/`mprotect` triggers cross-core TLB shootdown IPIs; KPTI adds a ~100-cycle `CR3` switch per syscall (mitigated by PCID + syscall batching).
- **Three first checks on any new service:** `grep PageTables /proc/meminfo`, `grep AnonHugePages /proc/$PID/smaps_rollup`, and `perf stat -e dTLB-load-misses`.

**Previous:** [02. CPU Caches, Coherence & Data Layout](02-cpu-caches-coherence-and-data-layout.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [04. Allocators, Fragmentation & NUMA](04-allocators-fragmentation-and-numa.md)
