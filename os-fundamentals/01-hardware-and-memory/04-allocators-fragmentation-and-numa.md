[← OS Fundamentals Index](../README.md) · Chapter 04 of 22 · Track: Hardware & Memory Floor

# 04. Memory Allocators, Fragmentation & NUMA

> **On a modern server, `malloc` is a distributed system inside your process, and RAM has both an address and a physical owner.** Resident memory inflating to 3× your live data and p99 latency jumping 50% after moving to a bigger box come from the same two layers: how your allocator chops pages into objects, and which CPU socket first wrote to each page.

## 1. The Engineering Problem

[Chapter 03](03-virtual-memory-tlb-and-paging.md) stopped where the kernel hands your process 4 KiB virtual pages. Application code asks for 33-byte strings and 1 KiB buffers, not raw pages. The layer in between—your userspace allocator plus Non-Uniform Memory Access (NUMA) placement—surfaces in production in three painful ways:

- **OOM-killed with a half-full Java heap.** Your Spring Boot service runs `-Xmx4g` with 2.8 GiB live heap inside a 6 GiB Kubernetes container. The kernel Out-Of-Memory (OOM) killer shoots it anyway because Resident Set Size (RSS)—physical RAM backing the process—hit 6.1 GiB. The extra 3 GiB is native C memory: thread stacks, direct buffers, JNI (Java Native Interface) libraries like RocksDB, and bloated glibc arenas.
- **p99 latency doubles on a bigger instance.** Same code, more cores, more RAM, worse tail latency. On a multi-socket server, half of RAM sits across an interconnect 50–60 ns farther away, adding a silent 30–80% memory-latency penalty.
- **RSS climbs and never drops.** Traffic spikes 3× and subsides; every object is freed, yet RSS stays pinned at the peak. There is no leak—a lone surviving 64-byte object inside an otherwise empty 2 MiB region blocks the OS from reclaiming the page.

A **leak** means you lost the pointer. **Fragmentation and retention** mean you freed the object and the memory still cannot be reused or returned. Confusing the two wastes days chasing phantom leaks.

## 2. The Mental Model in One Picture

Calling `malloc(64)` almost never talks to the kernel. A fast hit takes ~15 ns by popping a pointer off a local list; a slow miss traps into the kernel, takes a page fault, and locks in a NUMA node permanently.

```text
  your code        malloc(1024)       free(p)
      │                 │                │
      ▼                 ▼                ▼
 ┌────────────────────────────────────────────────────┐
 │ LAYER 3: ALLOCATOR FRONT-END                       │
 │  per-thread or per-CPU cache, lock-free            │
 │  hit = ~10-20 ns (pointer pop)                     │
 └─────────────────────────┬──────────────────────────┘
                           │ miss / overflow
                           ▼
 ┌────────────────────────────────────────────────────┐
 │ LAYER 2: ALLOCATOR MIDDLE-END                      │
 │  size-class bins, arenas, transfer caches          │
 │  locked or atomic; ~50-300 ns                      │
 └─────────────────────────┬──────────────────────────┘
                           │ needs virtual range
                           ▼
 ┌────────────────────────────────────────────────────┐
 │ LAYER 1: KERNEL VIRTUAL MEMORY                     │
 │  mmap / brk hand out EMPTY virtual ranges (~1-3us) │
 └─────────────────────────┬──────────────────────────┘
                           │ first write to page
                           ▼
 ┌────────────────────────────────────────────────────┐
 │ LAYER 0: PHYSICAL FRAME + NUMA NODE                │
 │  page fault -> buddy alloc on FAULTING CPU's node  │
 │  ~1-4 us, and NUMA placement is now FIXED          │
 └────────────────────────────────────────────────────┘
```

The Kafka analogy is exact: **size classes** are topics, the **per-thread cache** is the producer batch (`linger.ms`), **arenas** are partitions preventing lock contention, and returning pages to the OS is background compaction. Over-partitioning wastes RAM; under-partitioning builds a hot lock.

Because allocators grab multi-megabyte regions from the kernel and recycle them forever, the NUMA node of a 64-byte object was decided long ago by whichever thread first touched its backing page.

## 3. How It Actually Works

### 3.1 How `malloc` Works: `brk`, `mmap`, Size Classes & Arenas

Allocators obtain virtual address space via two syscalls:

- **`brk` / `sbrk`**: extends one contiguous heap segment upward for main-thread small allocations. It can only shrink from the top; one long-lived object at the top pins everything below it.
- **`mmap(MAP_ANONYMOUS)`**: maps independent, zero-filled virtual ranges anywhere. Each range can be returned independently via `munmap`.

Neither syscall allocates physical RAM. Calling `mmap` for 1 GiB finishes in ~2 µs with zero RSS change. Calling `memset` across that 1 GiB triggers 262,144 minor page faults (one per 4 KiB page), taking ~200–400 ms as the kernel allocates, zeroes, and maps frames. **Allocating is cheap; touching is expensive.**

To avoid scanning arbitrary free gaps, every allocator rounds requests up to fixed **size classes** and dedicates whole pages (slab runs) to one class:

```text
  req 33 B ─┐
  req 40 B ─┼─► class 48 B ─► page of 48 B slots only
  req 48 B ─┘                 ┌──┬──┬──┬──┬──┬──┐
                              │##│  │##│##│  │  │
                              └──┴──┴──┴──┴──┴──┘
                               used  free (O(1) pop)
```

Linux's default allocator, **glibc `ptmalloc2`**, prepends an 8-byte size/flags header to every live block (free blocks reuse the first 16 payload bytes as doubly-linked `fd`/`bk` list pointers):

```text
  glibc 64-bit chunk layout
  ┌──────────────────┬────────────────────────────────┐
  │ prev_size (8 B)  │ size (8 B) + 3 flag bits       │
  ├──────────────────┴────────────────────────────────┤
  │  your pointer -> payload starts here              │
  │  (when FREE, first 16 B hold fd/bk list pointers) │
  └───────────────────────────────────────────────────┘
  chunk = max(32, align16(n + 8))
```

Freed glibc chunks land in five tiers: **`tcache`** (64 lock-free per-thread bins, default `tcache_count=7` chunks each up to `tcache_max=1032` B), **fastbins** (10 LIFO lists for tiny objects), the **unsorted bin** (deferred sorting), **62 small bins** (<1 KiB, exact O(1) FIFO), and **63 large bins** (sorted best-fit). A `malloc(n)` walks this exact order before asking the kernel:

```text
  malloc(n)
    1. tcache bin hit?         -> pop, DONE (lock-free)
    2. fastbin / smallbin hit? -> pop/unlink, DONE
    3. scan unsorted bin       -> sort & check exact fit
    4. large bin best-fit?     -> split, DONE
    5. carve from arena top    -> DONE
    6. n >= mmap_threshold?    -> syscall mmap / sbrk
```

To avoid a single global heap lock, glibc splits memory into independent **arenas** (each non-main arena reserves a 64 MiB virtual heap). Here is the trap:

```text
  ┌──────────┐    ┌──────────┐    ┌──────────┐
  │ arena 0  │    │ arena 1  │    │ arena 2  │
  │ sbrk     │    │ 64 MiB   │    │ 64 MiB   │
  │ bins+lck │    │ bins+lck │    │ bins+lck │
  └────▲─────┘    └────▲─────┘    └────▲─────┘
     T1,T4           T2,T5           T3,T6

  Free RAM in arena 1 can NEVER serve arena 2.
```

By default, glibc caps arenas at `8 × online CPUs` (`sysconf(_SC_NPROCESSORS_ONLN)`). Inside a 2-CPU Kubernetes pod running on a 128-core host, glibc sees 128 CPUs and allows **1,024 arenas**. Worse, glibc's `mmap_threshold` (128 KiB default) is **dynamic**: freeing one 8 MiB buffer raises the threshold to 8 MiB (up to 32 MiB) and doubles `trim_threshold`, teaching glibc to hoard freed multi-megabyte chunks instead of returning them. Explicitly setting `mmap_threshold` disables dynamic inflation.

### 3.2 Fragmentation vs Retention (and Worked Math)

Four distinct mechanisms inflate RSS above live payload bytes:

```text
  1) INTERNAL FRAGMENTATION (waste inside slot)
     req 33 B -> [##########|░░░░░] 48 B slot (31% waste)

  2) EXTERNAL FRAGMENTATION (unusable gaps)
     [A][free 40][B][free 24][C][free 32]
     malloc(80) -> 96 B free total, none contiguous!

  3) RETENTION (lone survivor pins a huge page)
     2 MiB page = 32,768 slots of 64 B (32,767 freed)
     [░░░░░░░░░░░░░░│#│░░░░░░░░░░░░░░░░░]
                     ▲ 1 live 64 B obj -> 32,768:1 RSS!
```

The fourth is **virtual-address fragmentation**: each distinct mapping creates a kernel Virtual Memory Area (VMA). Tens of thousands of VMAs slow `fork` and page faults and can hit `vm.max_map_count` (default 65,530).

Track one ratio—popularized by Redis: `fragmentation_ratio = RSS / allocator_live_bytes`. Healthy services sit near `1.0–1.2`; above `1.5` warrants inspection. Always evaluate it near peak load: filling 5 GiB and deleting 2 GiB reads `1.67` with zero real fragmentation.

Three quick calculations separate myth from reality:

1. **Header tax on power-of-two buffers:** 1,000,000 live 1,024 B buffers. glibc computes `align16(1024 + 8) = 1,040 B` → **991.8 MiB** vs 976.6 MiB useful (**15.3 MiB / 1.56%** header tax). Headerless allocators (`jemalloc`, `tcmalloc`, `mimalloc`) pay ~0.2% out-of-band metadata (~2 MiB).
2. **Size-class rounding dominates small objects:** 1,000,000 live 33 B strings. Both glibc and jemalloc round 33 B to a 48 B slot → **45.8 MiB** for 31.5 MiB of data (**45.5% waste in both**). Swapping allocators cannot fix this—compacting data structures does (Valkey 9.1 cut string overhead up to 44% by redesigning key layouts, not swapping `malloc`).
3. **Arena multiplication eats containers:** 32 worker threads on a 64-core host, each peaking at 20 MiB at staggered times so concurrent live data stays ~30 MiB. One shared arena uses ~30 MiB. glibc defaults give each thread its own arena that never shrinks: `32 × 20 MiB = 640 MiB` RSS (**21× inflation**) plus `32 × 64 MiB = 2 GiB` Virtual Size (VSZ). Setting `MALLOC_ARENA_MAX=2` or switching to a per-CPU allocator collapses RSS back near the concurrent peak.

### 3.3 The Allocator Field & Zero-Allocation Patterns

Every general allocator chooses a different point on the speed / scalability / compactness triangle:

| Allocator | Front-End & Header | Huge Pages & Status | Best Fit |
| :--- | :--- | :--- | :--- |
| `ptmalloc2` (glibc) | Per-thread `tcache`; 8 B header | Opt-in tunable; default everywhere | Low-thread services; zero-dep baseline |
| `jemalloc` | Per-thread `tcache`; headerless | HPA mode; Meta unarchived Mar 2026 | Steady RSS: Redis, Valkey, ClickHouse, MySQL, TiKV |
| `tcmalloc` (Google) | Per-CPU via `rseq`; headerless | Temeraire 2 MiB backend; active | High-concurrency C++ fleets, many cores |
| `mimalloc` (MS) | Per-page free lists; headerless | v3 THP-aware 2 MiB purge; active | Low latency, cross-thread frees, Apache Arrow |

- **`jemalloc` revival:** After being briefly archived in June 2025, **Meta reversed course in March 2026**, unarchived `jemalloc`, and resumed active maintenance—including its Hugepage Allocator (HPA) mode and AArch64 improvements. It remains the gold standard for tight size classes (4 per power of two), low fragmentation, and introspection (`mallctl`, `jeprof`).
- **`tcmalloc`'s `rseq` trick:** Linux Restartable Sequences (`sys_rseq`) let `tcmalloc` shard caches per **logical CPU** (~256 KiB/CPU) rather than per thread. A 500-thread service on 64 cores holds 64 caches instead of 500. Its Temeraire backend packs objects into whole 2 MiB huge pages and returns empty ones cleanly.
- **`mimalloc`'s page-centric sharding:** Instead of one global list per size class, `mimalloc` puts a free list inside each 64 KiB page. Objects allocated together in time land adjacent in cache lines, empty pages are spotted immediately for eager purging, and cross-thread frees use a lock-free Compare-And-Swap (CAS) onto a per-page foreign list. Security-focused siblings like Chrome's PartitionAlloc and Android's Scudo separate metadata from heap payloads—a design `mimalloc` v3 also adopts.

```text
  CONVENTIONAL: one list per class -> scattered pages
   class 48 -> [pgA]->[pgC]->[pgA]->[pgB] (pointer chase)

  MIMALLOC: one free list per 64 KiB page
   page A (48 B): [free]->[free]->[free]  (cache-local)
   page B (48 B): [free]->[free]          (easy to purge)
```

In ultra-low-latency paths (trading engines, market-data handlers), **the fastest allocator is the one you never call**. Even a 15 ns fast path has a multi-microsecond slow path when a cache misses or faults. Four deterministic patterns replace runtime `malloc`:

1. **Preallocate + pre-touch + `mlockall(MCL_CURRENT | MCL_FUTURE)`:** allocate and write every page at startup, then lock pages in RAM so the kernel never swaps or reclaims them.
2. **Object pools:** contiguous array of fixed-size objects plus an O(1) free-index stack (pop = acquire, push = release; zero locks if thread-local).
3. **Bump / arena allocators:** advance one pointer (~3 instructions) during a request; free everything at once (`bump = start`, 1 instruction) when the request ends.
4. **Fixed-size slabs:** one region per type—exactly how the Linux kernel's **SLUB** allocator (the sole kernel slab allocator since 6.8; inspect via `/proc/slabinfo`) manages kernel objects.

```text
  Request-scoped bump arena (16 MiB preallocated)
  ┌─────────────────────────┬─────────────────────────┐
  │ used .................. │ free                    │
  └─────────────────────────▲─────────────────────────┘
                            bump
  alloc(n): p = bump; bump += align(n); return p (~3 ins)
  reset():  bump = start   (frees ALL in 1 instruction)
```

### 3.4 NUMA Topology, First-Touch & Memory Policy

Each CPU socket owns memory controllers wired to local DIMMs (memory sticks) and links to other sockets over Intel Ultra Path Interconnect (UPI) or AMD Infinity Fabric:

```text
  ┌──────────── Socket 0 (Node 0) ────────────┐
  │  Cores 0-47  ─► L3 ─► Mem Ctrl ─► DIMMs   │
  └─────────────────────┬─────────────────────┘
                        │ UPI / Infinity Fabric
  ┌─────────────────────┴─────────────────────┐
  │  Cores 48-95 ─► L3 ─► Mem Ctrl ─► DIMMs   │
  └──────────── Socket 1 (Node 1) ────────────┘

  Core 3 -> Node 0 DRAM : LOCAL  (~80-90 ns)
  Core 3 -> Node 1 DRAM : REMOTE (~130-150 ns, 1.5-1.8x)
```

**Single-socket servers are often NUMA too.** Intel Sub-NUMA Clustering (SNC) and AMD Nodes Per Socket (NPS)—splitting Core Complex Dies (CCDs) into 2 or 4 domains—make a single-socket EPYC in NPS4 mode expose four NUMA nodes. Compute Express Link (CXL) adds CPU-less remote memory nodes for tiered capacity. Linux learns topology from firmware **SLIT** (System Locality Information Table, where distance `10` = local) and **HMAT** (Heterogeneous Memory Attribute Table, exposing rated latency/bandwidth under `/sys/devices/system/node/nodeX/access1/` for CPUs vs `access0/` for all initiators).

**What remote access costs in practice:** Streaming 1 GiB (16.78M 64-byte cache lines) with 10 prefetch misses in flight takes `16.78M × (90/10 ns) ≈ 151 ms` locally vs `16.78M × (145/10 ns) ≈ 243 ms` remotely (**~1.6× slower**). Worse, pointer-chasing workloads (Java object graphs, hash maps, B-trees) have **1 miss in flight**, so the raw 50–60 ns penalty lands unhidden on every dependent load—directly inflating p99.

**The #1 NUMA bug is Linux's First-Touch Policy.** Physical pages are placed on the NUMA node of the CPU taking the **first write page fault**—not the thread that called `malloc`, and not the threads that read it later:

```text
  t=0  Main thread (Node 0): p = malloc(64 GiB)
       -> virtual range only; NO physical node chosen

  t=1  Main thread (Node 0): memset(p, 0, 64 GiB)
       -> 16M faults on Node 0 -> ALL 64 GiB on Node 0!

  t=2  Workers pinned to Node 1 read p
       -> 100% REMOTE accesses, forever
```

**Fix:** parallel first-touch—each worker thread touches its own partition from the CPU where it will run.

To override first-touch, Linux resolves policy from narrowest to broadest scope. Task policy is inherited across `fork` and `exec` (which is how `numactl` works), while VMA policy governs anonymous mappings only. Policy changes **only affect future faults** unless you explicitly migrate pages (`migrate_pages` / `numactl --migrate`).

```text
  ┌───────────────────────────────────────────────────┐
  │ SYSTEM default: MPOL_LOCAL (broadest)             │
  │  ┌─────────────────────────────────────────────┐  │
  │  │ TASK: set_mempolicy() (fork + exec inherit) │  │
  │  │  ┌───────────────────────────────────────┐  │  │
  │  │  │ VMA: mbind(addr, len)  (narrowest;    │  │  │
  │  │  │      anonymous pages only)            │  │  │
  │  │  └───────────────────────────────────────┘  │  │
  │  └─────────────────────────────────────────────┘  │
  └───────────────────────────────────────────────────┘
```

| `mempolicy` Mode | Behavior |
| :--- | :--- |
| `MPOL_LOCAL` | Default: allocate on faulting CPU's node |
| `MPOL_BIND` | Strict nodes only; reclaims/OOMs rather than spill |
| `MPOL_PREFERRED_MANY` | Prefer node set; spill to others under pressure |
| `MPOL_INTERLEAVE` | Round-robin pages across nodes (shared caches) |
| `MPOL_WEIGHTED_INTERLEAVE` | Proportional round-robin (DRAM + CXL bandwidth) |

Watch two kernel knobs:
- **`vm.zone_reclaim_mode`**: leave at `0` (default) for databases and caches so Linux spills to remote RAM instead of stalling to reclaim local page cache. Setting it to `1` causes brutal latency spikes on Postgres, Kafka, and Redis.
- **`kernel.numa_balancing` (AutoNUMA)**: periodically unmaps pages to trigger hinting faults and migrate hot pages toward threads. Useful for unpinned general workloads; **turn it off (`0`)** if you pin threads/memory manually, or the kernel injects random microsecond faults fighting your layout. Also check Network Interface Card (NIC) affinity via `/sys/class/net/eth0/device/numa_node` so packet Direct Memory Access (DMA) lands on the same socket as your receive threads.

### 3.5 Huge Pages Meet the Allocator & the JVM Stack

[Chapter 03](03-virtual-memory-tlb-and-paging.md) covers how 2 MiB pages cut Translation Lookaside Buffer (TLB) misses by 512× and details Transparent Huge Pages (THP) and multi-size THP (mTHP). At the allocator layer, huge pages cut both ways: if THP is set to `always`, a lone 64-byte survivor pins **2 MiB** instead of 4 KiB—amplifying retention 512×. The server consensus is `THP=madvise`, letting hugepage-aware allocators (`tcmalloc` Temeraire, `jemalloc` HPA, `mimalloc` v3, JVM `-XX:+UseTransparentHugePages`) request 2 MiB backing only for dense regions.

Know how your allocator returns memory to the OS:
- **`madvise(MADV_DONTNEED)`**: drops physical pages immediately. RSS falls right away; next touch takes a fresh zero-fill fault.
- **`madvise(MADV_FREE)`**: marks pages lazily reclaimable under pressure. RSS stays high in `top` (looking like a leak!) until the kernel needs RAM, while re-touching avoids a page fault (`jemalloc`'s `muzzy` decay uses this).

On the JVM, `-Xmx` bounds **only the top box** of a two-layer memory stack:

```text
  ┌───────────────────────────────────────────────────┐
  │ JAVA HEAP (-Xms / -Xmx): GC-managed, compacting   │
  ├───────────────────────────────────────────────────┤
  │ NATIVE MEMORY (glibc / C allocator)               │
  │  Metaspace | JIT Code Cache | GC card/mark tables │
  │  Thread stacks (~1 MiB ea) | Direct ByteBuffers   │
  │  JNI libs (RocksDB, Netty native, Zstd, TLS)      │
  └───────────────────────────────────────────────────┘
    Container OOM kills on RSS = BOTH boxes combined
```

Modern **JDK 25 LTS** and **JDK 27** (where Compact Object Headers are enabled by default, shrinking every Java object header from 12–16 B down to 8 B) cut heap waste dramatically, while three JVM flags control paging and NUMA:
- **`-Xms` = `-Xmx` + `-XX:+AlwaysPreTouch`**: faults and commits the full heap at startup instead of scattering faults and random NUMA placement across early traffic.
- **`-XX:+UseNUMA`**: splits young-generation regions per NUMA node in Parallel GC and Garbage-First (G1, via JEP 345) and guides placement in the Z Garbage Collector (ZGC) so thread-local allocations stay local (silently ignored on single-node hosts).
- **`-XX:NativeMemoryTracking=summary`** + **`-XX:MaxDirectMemorySize`**: enables Native Memory Tracking (NMT) for JVM native pools and fails loudly before off-heap buffers blow the Linux control group (`cgroup`) memory limit.

For zero-allocation Java (LMAX Disruptor, Aeron), preallocate ring buffers of mutable flyweights or use JDK's Foreign Function & Memory `MemorySegment` backed by scoped `Arena`s—avoiding non-deterministic GC pauses altogether.

## 4. In Production & Live Inspection

Real systems apply these rules directly: **Redis** and **Valkey** bundle `jemalloc` and use `activedefrag yes` (querying `jemalloc` run utilization to relocate lone survivors). **ClickHouse**, **MySQL**, and **TiKV** run `jemalloc` for predictable RSS; **Apache Arrow** favors `mimalloc` for cross-thread columnar throughput; **Kafka**, **Cassandra**, **Flink**, and **Elasticsearch** routinely export `MALLOC_ARENA_MAX=2` or `4` in containers.

Test an allocator swap in 10 minutes with zero code changes (note: `LD_PRELOAD` does not work on static or `setuid` binaries—link properly for production):

```bash
# 1. Cap glibc arenas in a containerized JVM
export MALLOC_ARENA_MAX=2

# 2. Swap to jemalloc (or libmimalloc.so) via LD_PRELOAD
LD_PRELOAD=/usr/lib/x86_64-linux-gnu/libjemalloc.so.2 \
MALLOC_CONF="background_thread:true,dirty_decay_ms:5000" \
  java -Xms4g -Xmx4g -XX:+AlwaysPreTouch -XX:+UseNUMA \
  -XX:NativeMemoryTracking=summary -jar service.jar

# 3. Inspect JVM native pools, RSS totals, and VMA count
jcmd <pid> VM.native_memory summary
pmap -x <pid> | tail -1
wc -l < /proc/<pid>/maps
```

Verify NUMA topology, NIC socket affinity, per-process page placement, and actual remote DRAM access latency live:

```bash
# Topology, distances, and single-socket SNC/NPS nodes
numactl --hardware
lscpu | grep -i numa
cat /sys/class/net/eth0/device/numa_node

# Per-process RSS per node + exact mapping breakdown
numastat -p <pid>
grep -E 'anon=|N[0-9]=' /proc/<pid>/numa_maps | head

# Sample local vs remote DRAM loads via CPU counters
perf mem record -p <pid> -- sleep 10
perf mem report --sort=mem --stdio | head -25

# Pin to Node 0 CPUs + prefer Node 0 (or interleave all)
numactl --cpunodebind=0 --preferred-many=0,1 ./svc
numactl --interleave=all ./shared-cache

# Verify zone_reclaim_mode (want 0) and page faults
sysctl vm.zone_reclaim_mode
perf stat -e page-faults,minor-faults,major-faults ./svc
```

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Symptom | First Triage Move |
| :--- | :--- |
| Container OOM, heap half full | Run NMT summary; set `MALLOC_ARENA_MAX=2` |
| RSS grows forever after spikes | Check `RSS/live`; tune decay or swap allocator |
| p99 worse on bigger instance | Run `numactl -H`, `numastat -p`, `perf mem` |
| CPU burned in `_int_malloc` | Profile locks; test `mimalloc`/`jemalloc` preload |
| Random multi-ms latency stalls | Disable `numa_balancing`; check `THP=madvise` |

**Gotchas that burn senior engineers:**
- **`MPOL_BIND` OOM cliffs:** Binding strictly to Node 0 OOM-kills your service when Node 0 fills up—even with 128 GiB free on Node 1. Use `--preferred-many` unless strict isolation is required.
- **`MADV_FREE` fake leaks:** Dashboards alerting on RSS will page you when `jemalloc` holds `muzzy` pages that the kernel can reclaim instantly. Check `dirty` vs `muzzy` stats or lower `muzzy_decay_ms`.
- **Why not buddy allocators or pure arenas everywhere?** Buddy allocators waste up to 47% internally (33 KiB → 64 KiB); pure arenas cannot free individual long-lived objects. Pair a request-scoped arena with a general allocator for the rest.
- **When NOT to optimize:** Do not pin NUMA nodes or hand-roll object pools on a 2-vCPU microservice with 50 ms p99 targets and 300 MiB RSS. Cap `MALLOC_ARENA_MAX=2`, verify `THP=madvise`, and spend your engineering budget on real bottlenecks.

## 6. 60-Second Cheat Sheet

- **`malloc` fast path vs slow path:** A local cache pop is ~15 ns; a kernel `mmap` plus first-write page fault is microseconds and permanently picks a NUMA node.
- **Container OOM killer mystery:** `-Xmx` bounds only Java heap. Native allocations + glibc's `8 × host_cores` arena cap cause 2–20× RSS bloat; fix first with `MALLOC_ARENA_MAX=2` and verify with `jcmd VM.native_memory`.
- **Three fragmentation modes:** Internal (size-class rounding—45% on 33 B objects regardless of allocator), external (gaps, solved by size classes), and retention (lone survivor pinning 4 KiB or 2 MiB under THP).
- **2026 allocator picks:** `jemalloc` (active again via Meta since Mar 2026, HPA mode) for rock-steady RSS; `tcmalloc` (`rseq` per-CPU caches) for high-thread-count C++; `mimalloc` for cross-thread speed and locality.
- **First-touch rules NUMA:** The thread taking the first write fault decides the physical node forever. Parallelize initialization or use `numactl --interleave=all` for shared read-mostly caches.
- **NUMA hygiene:** Check `numactl -H` even on single-socket boxes (SNC/NPS), keep `vm.zone_reclaim_mode=0`, disable `kernel.numa_balancing` when manually pinned, and verify with `/proc/<pid>/numa_maps`.
- **Low-latency rule:** Preallocate, pre-touch (`-XX:+AlwaysPreTouch` on JVM), `mlockall`, and pool or bump-allocate on the hot path so `malloc` and GC never fire mid-request.

**Previous:** [03. Virtual Memory, TLB & Paging](03-virtual-memory-tlb-and-paging.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [05. Tasks, clone/fork, COW & Containers](../02-kernel-and-concurrency/05-tasks-clone-fork-and-containers.md)
