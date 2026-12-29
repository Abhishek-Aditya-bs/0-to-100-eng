[← OS Fundamentals Index](../README.md) · Chapter 10 of 22 · Track: Storage & Networking

# 10. Storage, Page Cache, NVMe & Filesystems

> **Every layer between `write()` and physical NAND flash is a write-behind cache that lies about durability to buy throughput.** Storage engineering is knowing which lie each layer tells, which barrier forces the truth, and how to batch work behind as few barriers as possible.

Target platform: modern production Linux (**6.12 / 6.18 / 7.3 LTS** and **7.4 mainline**).

---

## 1. The Engineering Problem

A healthy JVM microservice or Postgres node handles 8,000 requests/second with p99 flat at 4 ms for hours. Then, with zero traffic change, plain `write()` calls freeze for **200 ms to 2 seconds** (for instance, a 700 ms stall every 30 seconds). CPU sits at 30% and there is no garbage-collection pause.

What happened is a **backpressure cliff**, not a slow disk. Your `write()` calls never touched storage: they copied bytes into the kernel's **page cache** and returned immediately. Dirty pages accumulated until total dirty memory crossed `vm.dirty_ratio`, at which point the kernel stopped flushing asynchronously and **put your application threads to sleep inside `write()`** until the device caught up.

Storage hides **four stacked durability lies**:

| Layer | The Lie | What Forces Truth |
| :--- | :--- | :--- |
| Page cache | "Write is on disk" | `fsync` / `fdatasync` |
| Drive DRAM cache | "Flush is safe" | `FLUSH` / `FUA` + PLP |
| Filesystem | "File is intact" | Journal / CoW + `fsync` |
| Cloud block disk | "IOPS are yours" | Provisioned IOPS cap |

In that table, `FUA` is **Force Unit Access** (write straight through a drive's volatile cache), **PLP** is **Power-Loss Protection** (capacitors that drain drive cache on power cut), **CoW** is **Copy-on-Write**, and **IOPS** is **I/O Operations Per Second**. Throughput is rarely your real bottleneck; **durability barriers** are. Every serious storage engine—Postgres, Kafka, RocksDB, ScyllaDB—is a machine for amortizing barriers across batches of work.

---

## 2. The Mental Model in One Picture

One `write(fd, buf, 4096)` on Linux with a Non-Volatile Memory Express (NVMe) Solid-State Drive (SSD) traverses six layers before bytes survive a power cut:

```text
  App: write(fd, buf, 4096)
        │  syscall + copy_from_user()
        ▼
  ┌────────────────────────────────────────────────────┐
  │ Virtual File System (VFS)                          │
  │   common interface for ext4 / XFS / btrfs          │
  └─────────────────────────┬──────────────────────────┘
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ Page Cache (struct folio: 4 KiB..2 MiB)  ◄── Lie 1 │
  │   pages marked DIRTY; write() returns now (~2 µs)  │
  └─────────────────────────┬──────────────────────────┘
                            │  async writeback or fsync
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ Filesystem (ext4 / XFS / btrfs)                    │
  │   allocate extents; commit journal or CoW tree     │
  └─────────────────────────┬──────────────────────────┘
                            │  submit_bio()
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ Block Layer (blk-mq)                               │
  │   per-CPU SW queues → HW queues + I/O scheduler    │
  └─────────────────────────┬──────────────────────────┘
                            │  NVMe SQ + PCIe doorbell
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ SSD Controller DRAM Cache                ◄── Lie 2 │
  │   Flash Translation Layer (FTL): LBA → NAND page   │
  │   Garbage Collection (GC) rewrites live pages      │
  └─────────────────────────┬──────────────────────────┘
                            │  FLUSH / FUA (or PLP cap)
                            ▼
  NAND Flash: program 4-16 KiB page, erase 1-8 MiB block
  (only place bytes survive unexpected power loss)
```

---

## 3. How It Actually Works

### 3.1 Page Cache, Folios, Dirty Ratios & Writeback Stalls

The **page cache** is an in-RAM hash map from `(inode, offset)` to file data—effectively a free Redis instance the kernel runs in front of every file. It grows into free memory and shrinks under memory pressure (see [Chapter 03](../01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md) for paging and reclaim). That is why `free -h` on a healthy server shows little "free" RAM and a huge `buff/cache` column.

Modern kernels manage the cache as **`struct folio`** objects—physically contiguous runs of 4 KiB up to 2 MiB tracked as one entry instead of hundreds of individual 4 KiB pages. Fewer lookups and refcounts speed up large sequential I/O; `ext4` gained large-folio regular-file support in Linux 6.16 (+37% sequential throughput), joining `XFS`.

```text
  OLD: 16 × 4 KiB pages → 16 lookups, 16 refcounts
  ┌──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┐
  └──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┘
  NEW: 1 × 64 KiB folio → 1 lookup, 1 refcount
  ┌───────────────────────────────────────────────┐
  └───────────────────────────────────────────────┘
```

On reads, a cache miss fetches the page and triggers **readahead** (default 128 KiB in `/sys/block/<dev>/queue/read_ahead_kb`), speculatively pulling sequential pages. Applications can override this via `posix_fadvise()` (`SEQUENTIAL`, `RANDOM`, or `DONTNEED` to evict).

Reads are self-limiting; writes are deferred obligations. Every cached page sits in one of three states: **clean** (matches disk), **dirty** (modified in RAM), or **writeback** (actively flushing to disk). Two kernel thresholds govern dirty memory—measured as a share of **available** memory (free + reclaimable), not total RAM:

```text
  Available RAM (free + reclaimable)
  0%                                             100%
  ├───────────────┬──────────────┬──────────────────┤
  │  Pure memcpy  │  Async flush │  SYNC THROTTLE   │
  │  pages age    │  in bg       │  write() sleeps! │
                  ▲              ▲
   dirty_background_ratio    dirty_ratio
       (default ~10%)       (default ~20%)
```

Independently, dirty pages older than `vm.dirty_expire_centisecs` (default 3000 = 30 s) become flush candidates, swept by flusher threads waking every `vm.dirty_writeback_centisecs` (default 500 = 5 s).

**Why ratios break on 256+ GiB hosts.** `vm.dirty_ratio` and `vm.dirty_bytes` are mutually exclusive (setting one zeroes the other). Consider a server with 200 GiB available RAM, default 20% `dirty_ratio`, and a 1.0 GB/s disk:

```text
  hard dirty cap = 200 GB × 0.20 = 40 GB
  drain_time     = 40 GB ÷ 1.0 GB/s = 40 seconds!
```

Once a burst hits 40 GB dirty, writers stall inside `write()` and any `fsync()` queues behind tens of seconds of unrelated dirty data. Fix it by setting **byte limits** from your tail-latency budget:

```text
  dirty_bytes = target_stall_s × device_write_rate
              = 0.2 s × 1.0 GB/s = 200 MB

  vm.dirty_bytes            = 209715200  # 200 MB
  vm.dirty_background_bytes = 104857600  # 100 MB
```

Lower byte caps do not shrink total I/O; they trade rare multi-second freezes for tiny steady flushes. The kernel also enforces per-device **Backing Device Info (BDI)** fairness so a slow USB/network disk cannot starve an NVMe volume, plus writeback throttling (`wbt_lat_usec`) that slows background flushes if read latency climbs.

### 3.2 Durability Lies, Barriers, Torn Writes & `O_DIRECT`

**`fsync` vs `fdatasync`.** `fsync(fd)` flushes dirty folios *and* all inode metadata (`mtime`, `atime`, size, block map). `fdatasync(fd)` flushes data plus only metadata needed to read it back—skipping timestamps unless the file grew. On an append-only log whose size grows every write, `fdatasync` still logs the inode size; on a **pre-allocated fixed-size Write-Ahead Log (WAL)** written in place (Postgres, RocksDB), `fdatasync` genuinely halves metadata I/O.

**Directory `fsync`.** Atomic file replacement (`write tmp` → `fsync tmp` → `rename(tmp, target)`) is still crash-unsafe unless you also call **`fsync(parent_dir_fd)`**. Without it, the new directory entry can vanish on power loss.

**Drive volatile caches and barriers.** Crossing the device's volatile DRAM cache requires two block-layer primitives: `REQ_PREFLUSH` (drain the entire drive cache first—one global stall) and `REQ_FUA` (**Force Unit Access**: send this single write straight to persistent media). Enterprise SSDs with onboard **Power-Loss Protection (PLP)** capacitors report `write through` in `/sys/block/<dev>/queue/write_cache`, letting the kernel skip expensive global flushes safely. Consumer SSDs without PLP often acknowledge `FLUSH` while mapping tables still sit in volatile DRAM—losing committed data on a hard power cut.

**fsyncgate and why databases PANIC.** Before Linux 4.13, failed writeback marked dirty pages clean and cleared the error on the first `fsync`—so retrying `fsync` after `EIO` falsely returned success while data was gone. Linux 4.13–4.16 fixed reporting with `errseq_t`, but failed dirty pages may still be evicted. Therefore PostgreSQL, InnoDB, and WiredTiger **PANIC immediately on `fsync` `EIO`** and replay from WAL. Never retry `fsync` and keep running.

**Torn writes and hardware atomic writes.** Databases use 8 KiB (Postgres) or 16 KiB (InnoDB) pages, while disks historically guaranteed atomicity only at 512 B or 4 KiB sectors. A power cut mid-page leaves a half-old, half-new **torn page**. Historically, InnoDB paid a **2× write and barrier tax** via its doublewrite buffer, and Postgres wrote entire pages into WAL on first touch after checkpoints (`full_page_writes`). Modern NVMe drives expose 16 KiB hardware atomicity via `pwritev2()` with `RWF_ATOMIC` (shipped in XFS in Linux 6.13/6.16 and `ext4` `bigalloc` in 6.16), letting engines turn off doublewrite safely:

```text
  Software doublewrite (2× bytes, 2 barriers):
    app ─► scratch write ─► fsync ─► real write ─► fsync

  Hardware atomic write (1× bytes, 1 barrier):
    app ─► pwritev2(RWF_ATOMIC) ─► fsync
```

Every popular backend durability knob maps directly onto these `fsync` barriers:

| System | Setting | Syscall-Level Effect |
| :--- | :--- | :--- |
| Redis | `appendfsync always` | `fsync` every command |
| Redis | `appendfsync everysec` | Async `fsync` 1×/sec |
| Kafka | `flush.messages` unset | No `fsync`; use replicas |
| Postgres | `synchronous_commit=off` | Return before WAL `fsync` |
| Postgres | `fsync=off` | Never `fsync`; corrupts |

**`O_DIRECT` (Direct I/O).** Opening a file with `O_DIRECT` uses **Direct Memory Access (DMA)** straight between your userspace buffer and the device, bypassing the page cache:

```text
  Buffered I/O:  App buf ─► Page Cache ─► DMA ─► NVMe
  O_DIRECT:      App buf ───────────────► DMA ─► NVMe
```

Use `O_DIRECT` when you already maintain a smarter semantic buffer pool (MySQL/InnoDB, RocksDB, ScyllaDB) to avoid double-caching RAM and dirty-ratio stalls. Three strict rules apply:
1. **Alignment:** buffer address, file offset, and transfer length must align to `logical_block_size` (512 B or 4096 B). In Java, `FileChannel` lacks `O_DIRECT`; you need `ByteBuffer.allocateDirect()` plus Foreign Function & Memory (Panama) or JNI.
2. **Not durable:** `O_DIRECT` bypasses the page cache, **not** the drive's volatile DRAM cache. You still need `fsync`, `O_DSYNC`, or `FUA`.
3. **No kernel readahead:** sequential `O_DIRECT` reads serialize unless you drive queue depth asynchronously with `io_uring` (see [Chapter 13](13-io-uring-and-modern-async-io.md)).

### 3.3 Block Layer, Inside the SSD & NVMe

The filesystem wraps pages into a **`bio`** (Block I/O descriptor: pages, sectors, flags). The multi-queue block layer (**`blk-mq`**) replaced Linux's single-lock legacy queue with two lockless tiers: per-CPU software queues feeding per-CPU hardware dispatch queues, each wired to its own **Message-Signalled Interrupts eXtended (MSI-X)** vector so completions land on the submitting core with hot L1/L2 caches (see [Chapter 06](../02-kernel-and-concurrency/06-syscalls-interrupts-and-context-switches.md)). Set `rq_affinity=2` for strict same-CPU completions and confirm `rotational=0` on SSDs.

| Scheduler | Behavior | Best For |
| :--- | :--- | :--- |
| `none` | FIFO + merge, lowest CPU | NVMe, fast SSDs |
| `mq-deadline` | Sector sort + R/W expiry | SATA SSD, zoned disks |
| `kyber` | Latency-target throttle | Shared SSD read SLO |
| `bfq` | Budget fair sharing | Desktops, noisy tasks |

On NVMe there are no mechanical seeks; sorting requests at 1M IOPS wastes CPU, making `none` the right default. `mq-deadline` (500 ms read / 5000 ms write expiry) fits SATA SSDs and is required for strict-order zoned devices.

**Inside the SSD.** NAND flash reads and programs in **4–16 KiB pages**, but can only **erase in 1–8 MiB blocks** (hundreds of pages). Because flash cannot overwrite in place, the drive's **Flash Translation Layer (FTL)** firmware maps every **Logical Block Address (LBA)** to a physical NAND page, appending new writes into open erase blocks like an internal log-structured merge tree.

To reclaim dead pages, SSD **Garbage Collection (GC)** copies live pages out of a victim block into a fresh block before erasing it, creating latency spikes and **Write Amplification Factor (WAF)**:

```text
  WAF = bytes_written_to_NAND ÷ bytes_written_by_host

  Victim block (16 pages): 7 live (L), 9 dead (.)
  Copy 7 live → free 9 pages:
    WAF = (9 host + 7 GC) ÷ 9 host = 1.78

  Nearly-full SSD (14 live, 2 dead):
  Copy 14 live → free 2 pages:
    WAF = (2 host + 14 GC) ÷ 2 host = 8.00!
```

At 95% full, WAF explodes and sustained write throughput collapses by 5–8×. Keep database volumes **under 80% full**, leave unpartitioned **over-provisioning** headroom (enterprise SSDs ship 3.2 TB usable from 4 TB raw NAND), and run periodic **`TRIM`/`discard`** (`fstrim.timer`) so the FTL knows deleted LBAs are dead. Beware **Quad-Level Cell (QLC)** drives: their small Single-Level Cell (SLC) write cache makes 20 GB benchmarks fly before production writes hit a 10× cliff.

**NVMe queues & doorbells.** Legacy Advanced Host Controller Interface (AHCI/SATA) had 1 queue of depth 32 and up to 9 uncacheable register writes per I/O. NVMe provides up to **65,535 queue pairs × 65,536 depth** with just **2** register writes per I/O:

```text
  Host RAM                         NVMe Controller
  ┌─────────────────────┐
  │ Submission Queue SQ │── 1. write cmd + ring MMIO ──►
  └─────────────────────┘      doorbell; DMA fetch
  ┌─────────────────────┐
  │ Completion Queue CQ │◄─ 2. DMA completion + MSI-X ──
  └─────────────────────┘      (or spin via IOPOLL)
```

Batching commands behind one Memory-Mapped I/O (MMIO) doorbell amortizes notification cost just like Kafka's `linger.ms`. For microsecond storage paths, `IORING_SETUP_IOPOLL` with `nvme.poll_queues` spins on the CQ instead of taking interrupts. NVMe over Fabrics runs this protocol over TCP or RDMA, and NVMe 2.4 adds controller-level IOPS/bandwidth QoS rate limiting.

**ZNS vs FDP (slashing WAF).** Mixed hot WAL writes and cold archive data in the same erase block force endless GC copies. **Zoned Namespaces (ZNS)** exposes strict append-only zones where the host runs GC (WAF → 1.0), but remains niche because it forces full application rewrites (e.g., RocksDB's zoned backend). **Flexible Data Placement (FDP)** has emerged as the preferred enterprise standard: namespaces stay normal random-writable block devices while the host tags writes with placement IDs/write streams (now supported through Linux's block layer and `io_uring`), isolating lifetimes into separate erase blocks without rewriting the storage engine:

```text
  Conventional (hot W + cold c mixed → GC copies c):
  ┌──────────────────────────┐
  │ W c W W c c W c W c W c  │
  └──────────────────────────┘

  FDP (placement IDs separate erase blocks, normal LBA):
  ┌──────────────┐  ┌──────────────┐
  │ W W W W W W  │  │ c c c c c c  │
  └──────────────┘  └──────────────┘
    dies together     never copied

  ZNS (host-managed append-only zones, host runs GC):
  ┌─ zone 0 ─┐ ┌─ zone 1 ─┐ ┌─ zone 2 ─┐
  │ append ► │ │ append ► │ │ full→rst │
  └──────────┘ └──────────┘ └──────────┘
```

### 3.4 Filesystems: ext4, XFS, btrfs & the bcachefs Lesson

Filesystems differ most in crash consistency: **journaling** (`ext4`, `XFS`) logs metadata changes before applying them in place; **Copy-on-Write (CoW)** (`btrfs`, ZFS) writes new data/metadata to free space and atomically flips a superblock pointer.

- **`ext4`:** Extent-based with delayed allocation, large folios (Linux 6.16), and `bigalloc` atomic writes. Use default `data=ordered` (journals metadata, flushes data first so crashes never expose stale blocks from deleted files)—avoid `data=journal` (~2× writes) and `data=writeback` (stale-data exposure risk). Safest general-purpose default.
- **`XFS`:** Splits storage into independent **Allocation Groups (AGs)** with per-AG free-space and inode B+trees, letting multi-core workloads allocate in parallel without a global lock. Adds delayed logging, `reflink` clones, block sizes larger than host page size (Linux 6.12), and `RWF_ATOMIC` multi-block atomic writes (6.13/6.16). Default for Postgres, MySQL, and Kafka; caveat: online shrinking is not supported.
- **`btrfs`:** Free snapshots, `send/receive` replication, per-block checksums, and transparent compression (metadata writeback gained +50% throughput in Linux 6.16). Great for container image layers and backups—**poor for in-place databases** because CoW fragments updated files (`chattr +C` / `nodatacow` disables checksums), and btrfs RAID 5/6 still carries a write-hole warning.
- **The `bcachefs` lesson:** Merged into Linux 6.7, `bcachefs` moved to externally maintained in mid-2025 after upstream governance conflicts and was **completely removed (~117k lines) from mainline Linux in kernel 6.18**. It now lives strictly out-of-tree via Dynamic Kernel Module Support (DKMS) modules. Technical merit alone is not production viability: in-tree filesystems get continuous kernel regression testing and distro security pipelines; out-of-tree modules shift that maintenance burden onto your ops team.

### 3.5 Worked Micro-Example: One 4 KiB Append + `fdatasync`

Suppose an app appends 4 KiB to an `ext4` (`data=ordered`) log on an enterprise PLP NVMe SSD:

```text
  t=0 µs    write(fd, buf, 4096)
            ├─ VFS → ext4 delayed-alloc extent reserve
            ├─ copy 4 KiB into page-cache folio
            └─ mark DIRTY, return               ~2 µs

  t=2 µs    fdatasync(fd)
            ├─ submit bio for dirty 4 KiB folio
            ├─ ext4 journal logs new inode size
            ├─ blk-mq (none) → NVMe SQ + doorbell
            ├─ DMA → FTL append → CQ + MSI-X
            └─ journal commit complete      ~60-150 µs

  Total durable append: ~70-150 µs
```

Comparing paths on the same 4 KiB durable append:
- **Buffered + `fdatasync` (PLP NVMe):** ~70–150 µs (`write()` ~2 µs + one device round trip + journal commit).
- **`O_DIRECT` + `fdatasync` (PLP NVMe):** ~65–145 µs (skips page-cache copy/pollution, still pays the exact same device round trip + metadata journal commit).
- **Consumer NVMe (no PLP, volatile cache):** ~300–1,000+ µs due to global `REQ_PREFLUSH` stalls.

```text
  max_durable_appends/s = 1 ÷ fsync_latency_s
                        = 1 ÷ 0.0001 s = 10,000 ops/s
```

One thread doing per-record `fdatasync` caps at **10k ops/s** on a 1M-IOPS SSD. Databases break this wall with **group commit**: batch concurrent arrivals behind one barrier so `throughput = batch_size ÷ fsync_latency_s`:

```text
  No group commit (4 threads, 4 barriers, 10k ops/s):
    T1 |--fsync--|
    T2            |--fsync--|
    T3                       |--fsync--|
    T4                                  |--fsync--|

  Group commit (4 threads, 1 barrier, 40k ops/s):
    T1 T2 T3 T4 append → |---- one fsync ----|
```

Per-request latency stays near 100 µs while aggregate throughput scales 4×—the exact mechanism behind Postgres `commit_delay`, InnoDB `innodb_flush_log_at_trx_commit`, Kafka `linger.ms`, and Redis `appendfsync everysec`.

---

## 4. In Production & Live Inspection

**How production engines use these layers:**
- **Kafka:** Pure page-cache engine. Give brokers a modest 6–8 GiB JVM heap and leave remaining RAM for page cache. Producers append without `fsync` (durability comes from cross-node replication via `acks=all`); consumers read via `sendfile()` zero-copy from RAM. When a slow consumer lags past the page cache, real disk reads spike and degrade the broker.
- **PostgreSQL 18+:** Buffered I/O (`shared_buffers` ~25% RAM + OS page cache) plus pre-allocated WAL `fdatasync` and background checkpoints. PostgreSQL 18 added native asynchronous I/O (`io_method=worker` or `io_uring`, `effective_io_concurrency=16`, `io_combine_limit=128 kB`) so scans keep NVMe queues saturated.
- **MySQL/InnoDB, RocksDB, ScyllaDB:** Opt out of the page cache with `O_DIRECT`. InnoDB pairs `innodb_flush_method=O_DIRECT` with a 60–80% RAM buffer pool; RocksDB's LSM compaction converts random writes into sequential runs friendly to SSD FTLs; ScyllaDB combines per-core sharding, `O_DIRECT`, and async I/O.
- **Cloud block storage (AWS EBS):** `gp3` scales to 80k IOPS / 2,000 MiB/s (3k baseline); `io2` Block Express reaches 256k IOPS / 4,000 MiB/s (<500 µs avg, 99.999% durability). Always check the EC2 **instance** EBS ceiling too, and treat local NVMe instance stores as ephemeral (wiped on stop/host replacement).

**Live inspection toolkit** (measure the suspect layer, plus one above and below):

```bash
# 1. Dirty memory, uninterruptible-sleep PIDs, & app WA
grep -E 'Dirty|Writeback|Cached' /proc/meminfo
ps -eo state,pid,comm | awk '/^D/'
cat /proc/self/io  # wchar vs write_bytes = app WA
sysctl vm.dirty_ratio vm.dirty_bytes \
       vm.dirty_background_ratio vm.dirty_background_bytes

# 2. Live device queue depth & latency (ignore %util!)
iostat -xz 1

# 3. Check volatile cache, scheduler, TRIM granularity
cat /sys/block/nvme0n1/queue/write_cache
cat /sys/block/nvme0n1/queue/scheduler
lsblk -D -o NAME,ROTA,DISC-GRAN,DISC-MAX,ZONED
nvme smart-log /dev/nvme0n1

# 4. eBPF attribution: per-disk histogram & slow PIDs
biolatency-bpfcc -D 10 1
biosnoop-bpfcc

# 5. Benchmark QD32 random reads & QD1 fsync commit rate
fio --name=rr --filename=/dev/nvme0n1 --rw=randread \
    --bs=4k --iodepth=32 --numjobs=4 --direct=1 \
    --ioengine=io_uring --runtime=60 --group_reporting

fio --name=wal --filename=./test.wal --rw=write \
    --bs=4k --iodepth=1 --numjobs=1 --direct=1 \
    --fsync=1 --size=1G --runtime=60
```

See [Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md) for deeper `biolatency`/`biosnoop` eBPF workflows.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Decision | Default Choice | Deviate When |
| :--- | :--- | :--- |
| NVMe scheduler | `none` | `mq-deadline` (zoned) |
| Dirty cap form | `_bytes` on big RAM | `_ratio` on small VMs |
| Caching mode | Buffered page cache | Own pool (`O_DIRECT`) |
| DB filesystem | `XFS` (or `ext4`) | `btrfs` for snapshots |

**Production gotchas that burn teams:**
- **The `iostat` `%util` trap:** On NVMe, 100% `%util` only means ≥1 I/O was in flight continuously—a drive can be 5% busy and show 100%. Use **`aqu-sz`** and **`r_await`/`w_await`** via Little's Law (`aqu-sz = IOPS × await_s`): 10k IOPS × 0.2 ms = `aqu-sz` ≈ 2; an `aqu-sz` of 60 with climbing `await` is true saturation.
- **Silent TRIM blackout:** Logical Volume Manager (LVM) and `dm-crypt` drop `discard` requests by default unless `issue_discards=1` (`lvm.conf`) and `discard` (`crypttab`) are enabled. Encrypted DB volumes silently accumulate 8× WAF for years.
- **Fresh-SSD benchmark illusion:** Benchmarking an empty drive measures unfragmented NAND and empty SLC caches—up to 5× faster than steady-state production. Always precondition full-drive before running `fio`.
- **When NOT to over-optimize:** Skip `O_DIRECT` unless you run a dedicated buffer pool; skip raw block devices (the margin over modern XFS rarely justifies rebuilding allocation and backup tooling); skip parity RAID 5/6 on NVMe (small-write penalty + write hole—replicate across hosts instead); skip ZNS/FDP until fleet-wide flash endurance is a real budget line—keeping volumes <80% full with over-provisioning captures most of the win for zero code changes.

---

## 6. 60-Second Cheat Sheet

- **Stall diagnosis:** Periodic 200 ms–2 s `write()` freezes at low CPU = `vm.dirty_ratio` synchronous throttling; switch to `vm.dirty_bytes` sized to `target_stall_s × disk_rate`.
- **Durability truth:** `fdatasync` beats `fsync` on pre-allocated WALs; `rename` needs parent-dir `fsync`; `O_DIRECT` is **not** durable without `fsync`/`FUA`; PANIC and replay WAL on `fsync` `EIO`.
- **Barrier ceiling:** One `fdatasync` per 4 KiB write caps a 1M-IOPS NVMe at ~10k ops/s; use **group commit** to amortize barriers.
- **NVMe & `blk-mq`:** Per-CPU lockless queues + MSI-X; keep scheduler at `none`; monitor `aqu-sz` and `await`, never `%util`.
- **SSD physics:** Erase blocks (MiB) >> write pages (KiB) drives GC and WAF; stay <80% full, verify `TRIM` passes through LVM/`dm-crypt`, prefer **FDP** over ZNS for enterprise write isolation.
- **Filesystem pick:** `XFS` for parallel DBs and `RWF_ATOMIC`; `ext4` (`data=ordered`) for safe general servers; `btrfs` for snapshots (never in-place DBs); `bcachefs` was removed from mainline Linux 6.18.

**Previous:** [09. Lock-Free Programming, RCU & Ring Buffers](../02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [11. Network RX/TX Path, NAPI & Packet Steering](11-network-rx-tx-path-napi-and-steering.md)
