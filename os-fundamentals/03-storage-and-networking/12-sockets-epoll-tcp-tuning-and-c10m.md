[← OS Fundamentals Index](../README.md) · Chapter 12 of 21 · Track: Storage & Networking

# 12. Sockets, epoll, TCP Tuning & C10M

> **The socket layer is a stack of bounded queues sitting between the packet engine and your event loop.** Most mysterious 40 ms tail spikes, throughput walls, and silent connection drops are not "a slow network"—they are one of these queues mis-sized, over-buffered, or drained too slowly, each leaving an exact kernel counter behind.

---

## 1. The Engineering Problem

Two production incidents recur across almost every backend fleet:

1. **The shrinking receive buffer.** Your market-data or telemetry consumer calls `setsockopt(SO_RCVBUF, 1 MiB)`—which Linux doubles to 2 MiB—yet TCP stalls after ~80 KiB of small frames and `TcpExtPruneCalled` climbs. Or a gRPC microservice with 400 µs handler time shows a clockwork **41 ms p99.9** that never appears in Java Flight Recorder (JFR) or Micrometer.
2. **The ghost SYN drop.** During a sudden traffic burst, an Envoy proxy or Nginx ingress silently drops new connections while CPU sits at 40% headroom.

Standard tools miss both bugs. `tcpdump` sees frames on the wire *outside* the host; application timers start *after* `read()` returns. Everything decisive happens inside the socket layer between them. [Chapter 11](11-network-rx-tx-path-napi-and-steering.md) traced packets from the Network Interface Card (NIC) ring through New API (NAPI) polling and Queueing Disciplines (qdiscs). This chapter takes over at the socket boundary: how buffers account for memory, how `epoll` wakes threads, which TCP knobs move p99, and how to scale to 10 million connections (C10M).

---

## 2. The Mental Model in One Picture

Every TCP socket lives inside `struct sock`, flanked by two handshake queues on accept, two memory-budgeted packet queues on data transfer, and an `epoll` notification tree pushing readiness to userspace.

```text
  Incoming packet / SYN (from NAPI + IP + TCP in Ch 11)
        │
        ▼
  ┌───────────────────────────────────────────────────┐
  │ 1. SYN Queue (half-open)   [tcp_max_syn_backlog]  │
  │    Overflow -> SYN cookies or TcpExtTCPReqQFull   │
  └──────────────────────┬────────────────────────────┘
                         │ final ACK of 3-way handshake
                         ▼
  ┌───────────────────────────────────────────────────┐
  │ 2. Accept Queue (ready)  [min(backlog,somaxconn)] │
  │    Overflow -> drop ACK (ListenOverflows++)       │
  └──────────────────────┬────────────────────────────┘
                         │ accept4() -> established fd
                         ▼
  ┌───────────────────────────────────────────────────┐
  │ 3. struct sock (per-connection memory budgets)    │
  │  RX (billed in truesize against sk_rcvbuf):       │
  │   sk_receive_queue + sk_backlog + OFO rb-tree     │
  │  TX (billed in truesize against sk_sndbuf):       │
  │   sk_write_queue -> cwnd / rwnd / pacing gates    │
  └──────────────────────┬────────────────────────────┘
                         │ sk_data_ready() (in softirq)
                         ▼
  ┌───────────────────────────────────────────────────┐
  │ 4. struct eventpoll                               │
  │   rbr     : red-black tree of watched FDs O(logN) │
  │   rdllist : doubly-linked ready list      O(1)    │
  │   ovflist : arrivals while harvesting rdllist     │
  └──────────────────────┬────────────────────────────┘
                         │ epoll_wait() splices rdllist
                         ▼
  User Event Loop: recvmsg() / sendmsg() (frees skbs)
```

Read this top to bottom: a packet is not "delivered" when TCP validates it. Its memory stays charged until `recvmsg()` copies it out and frees the `sk_buff` (socket buffer)—which is what actually re-opens the TCP receive window. A 5 ms JVM garbage-collection pause freezes the peer's send window for 5 ms.

---

## 3. How It Actually Works

### 3.1 Socket Buffers, `truesize` & Autotuning

`sk_rcvbuf` and `sk_sndbuf` do **not** count payload bytes. They charge **`truesize`**: the full kernel memory footprint of every `sk_buff`, including `struct sk_buff`, `skb_shared_info`, and the *entire* driver page fragment holding the packet—even if the frame carried only 64 or 100 bytes. Moreover, `sk_rcvbuf` is a shared budget covering three receive structures: `sk_receive_queue`, `sk_backlog` (packets arriving while a user thread holds the socket lock; overflow increments `TcpExtTCPBacklogDrop`), and the Out-Of-Order (OFO) red-black tree (replaced a quadratic linked list in Linux 4.9; `TcpExtTCPOFOQueue` / `TcpExtTCPOFODrop`).

```text
  100-byte payload inside a half-page driver buffer:
  ┌─────────────────────────────────────────────────┐
  │ Driver DMA buffer: 2,048 B  ([100 B] + slack)   │
  └─────────────────────────────────────────────────┘
  + struct sk_buff (~232 B) + skb_shared_info (~320 B)
  = truesize ≈ 2,600 B charged to sk_rcvbuf (~4% eff.)
```

Linux bills `truesize` so a chatty or hostile peer cannot pin gigabytes of kernel RAM with tiny frames. Because memory stays pinned until `read()` runs, TCP discounts its advertised receive window by the payload-to-memory ratio:

```text
  advertised_window ≈ free(sk_rcvbuf) × scaling_ratio
  scaling_ratio     = payload_bytes ÷ truesize_bytes
```

**Worked micro-example: why a 2 MiB buffer holds ~80 KiB.** Suppose a market-data or telemetry feed emits unbatched 100-byte frames (no Generic Receive Offload (GRO) merges) and you request `SO_RCVBUF = 1 MiB`:

```text
  1. Kernel doubles SO_RCVBUF -> sk_rcvbuf = 2,097,152 B
  2. One 100 B frame charges  -> truesize ≈ 2,600 B
  3. Max frames in buffer     -> 2,097,152 ÷ 2,600 ≈ 806
  4. Usable payload stored    -> 806 × 100 ≈ 80,600 B
                                 (~80 KiB; ~3.8% eff.)
  5. At 10 ms RTT, max throughput = window ÷ RTT
                                  = 80,600 ÷ 0.010 s
                                  ≈ 8.06 MB/s (64 Mbps!)
```

With 64-byte frames, efficiency falls to ~2.5% (~52 KiB usable). On kernels **before Linux 6.6**, that discount was a static guess (`net.ipv4.tcp_adv_win_scale = 1`, assuming 50% efficiency). TCP advertised a ~1 MiB window for traffic it could only buffer ~80 KiB of—a **~13× over-promise**—forcing TCP to **prune** (collapse or drop skbs, spiking `TcpExtPruneCalled`, `TcpExtRcvPruned`, and `TcpExtTCPRcvCollapsed`). Linux 6.6+ measures `scaling_ratio` live from actual traffic, making `tcp_adv_win_scale` obsolete.

**Autotuning vs `SO_RCVBUF`:** With `net.ipv4.tcp_moderate_rcvbuf = 1`, Linux scales each socket automatically using the connection's live Bandwidth-Delay Product (`BDP = bandwidth × RTT`):
- `10 Gbps × 30 ms WAN RTT` → **~37.5 MB** in flight.
- `25 Gbps × 200 µs intra-rack RTT` → **~625 KB** in flight.

| Sysctl | Default | Role |
| :--- | :--- | :--- |
| `net.ipv4.tcp_rmem` | `4K / 128K / ≤32M` | RX autotune min/def/max |
| `net.ipv4.tcp_wmem` | `4K / 16K / ≤4M` | TX autotune min/def/max |
| `tcp_moderate_rcvbuf` | `1` (enabled) | Dynamic RX scaling |
| `net.ipv4.tcp_mem` | Pages (lo/pr/hi) | System-wide TCP cap |

That 60× BDP gap explains why **hardcoding `setsockopt(SO_RCVBUF)` (or Java `ServerSocket.setReceiveBufferSize()` / Netty `ChannelOption.SO_RCVBUF`) is a trap**: it sets `SOCK_RCVBUF_LOCK` and permanently disables autotuning. Four rules to keep straight:
1. Linux doubles your request (`200 KB` → `400 KB`; minimum doubled: 256 B RX, 2048 B TX).
2. Requests are capped by `net.core.rmem_max` / `wmem_max` unless using `SO_RCVBUFFORCE` with `CAP_NET_ADMIN`.
3. On a listening socket, any buffer override must run **before `bind()`**, because TCP negotiates the window-scale shift during the SYN exchange—otherwise accepted connections silently cap at 64 KB.
4. Above `tcp_mem` pressure (counted in *pages*, not bytes), Linux aggressively shrinks windows across all sockets regardless of `tcp_rmem`.

The fix for tiny-packet stalls is never "set a 64 MiB buffer." It is **fewer, larger packets**: application batching (Kafka `linger.ms`), GRO, or `recvmmsg()`.

### 3.2 `epoll` Internals: Red-Black Tree, Ready List & Edge vs Level

`select(2)` and `poll(2)` are *pull* APIs that pay `O(N)` on **every call**: copy all N file descriptors (FDs) into kernel space, attach N wait-queue entries, scan all N for readiness, unregister all N, and copy back. Worse, `select()` uses a fixed `FD_SETSIZE = 1024` bitmask—passing FD ≥ 1024 silently corrupts memory.

`epoll` flips readiness to *push*:

```text
  select / poll (per call):  copy + attach + scan = O(N)

  epoll_ctl(ADD/MOD/DEL):    rbr rb-tree edit = O(log N)
                             register callback once
  packet arrives (softirq):  sk_data_ready()
                              -> ep_poll_callback()
                              -> append rdllist   = O(1)
  epoll_wait():              splice rdllist   = O(ready)
                             (new arrivals -> ovflist)
```

During `epoll_wait()`, the kernel splices `rdllist`, checks each item's live `->poll()` mask, copies events to userspace, and—for Level-Triggered (LT) watches only—re-queues still-ready FDs. Edge-Triggered (`EPOLLET`) FDs are simply removed from `rdllist`.

| Behavior | Level-Triggered (LT) | Edge-Triggered (`EPOLLET`) |
| :--- | :--- | :--- |
| Fires when | Data/space available | State transitions (new data) |
| Partial read | Fires again next wait | Silent until next packet |
| Required FD | Blocking or non-block | Must be `O_NONBLOCK` |
| Failure mode | Repeated busy wakeups | **Permanent single-FD stall** |

Edge-Triggered mode demands a non-blocking drain loop until `EAGAIN`. Stopping after a single `read()` leaves unread bytes stranded forever if no new packet arrives—a bug invisible under continuous load tests.

```c
for (;;) {
    ssize_t n = read(fd, buf, sizeof(buf));
    if (n > 0)           { handle(buf, n); continue; }
    if (n == 0)          { peer_closed(); break; }
    if (errno == EINTR)  { continue; }
    if (errno == EAGAIN) { break; } /* fully drained */
    handle_error(); break;
}
```

- **`EPOLLONESHOT`** disables an FD after one event until re-armed via `EPOLL_CTL_MOD`, letting thread pools process one socket per worker with zero locking.
- **`EPOLLEXCLUSIVE`** (Linux 4.5+) limits thundering-herd wakeups on a shared listener; `SO_REUSEPORT` (§3.4) removes the shared listener entirely.
- **Memory & JVM mapping:** Each watch consumes ~160 B on 64-bit Linux (~160 MB for 1M FDs, capped by `fs.epoll.max_user_watches`).

| Java / JVM Layer | Underlying epoll Mode |
| :--- | :--- |
| `java.nio.Selector` / Netty NIO | `EPollSelectorImpl`, LT |
| JDK Virtual Threads (Loom) | Poller threads over epoll, LT |
| Netty native `epoll` transport | Selectable LT/ET + `REUSEPORT` |

- **Why `epoll` cannot watch regular disk files:** Page-cache file descriptors always report immediately ready (`POLLIN | POLLOUT`) even when `read()` will block on NVMe I/O, so `epoll_ctl()` rejects regular files with `EPERM`. For true asynchronous file and zero-copy network I/O, move to `io_uring` ([Chapter 13](13-io-uring-and-modern-async-io.md)).

### 3.3 TCP Knobs That Actually Move p99

**1. Nagle + Delayed ACK = the 40 ms deadlock.** Writing a request as two small writes (header, then body) triggers the most common self-inflicted RPC stall:

```text
  Sender (Nagle ON)             Receiver (Delayed ACK)
  ─────────────────             ──────────────────────
  write(hdr, 20 B) ───────────► Got 20 B (< 1 MSS).
   (nothing unacked,             No reply yet -> hold
    sent immediately)            ACK up to 40 ms...
  write(body, 300 B)
   Nagle sees unacked
   data -> HOLDS body!
        ·    (40 ms idle deadlock)    ·
                   ◄─────────── Delayed ACK fires
  send(body, 300 B) ──────────►
```

Fix: set **`TCP_NODELAY`** on both ends for every RPC, database, or Kafka socket, and coalesce writes into one `writev()`/`sendmsg()` (e.g., Netty `CompositeByteBuf`).
- **`TCP_QUICKACK`** forces immediate ACKs, but Linux resets it back to delayed ACK automatically—never rely on setting it once.
- **`TCP_CORK` / `MSG_MORE`** do the inverse of `TCP_NODELAY`, holding partial frames (up to 200 ms) so HTTP headers + `sendfile()` body ship in full Maximum Segment Size (MSS) segments.
- **`TCP_NOTSENT_LOWAT`** (default `UINT_MAX`) caps unsent bytes queued inside TCP. Setting 64–128 KiB moves queueing into userspace so HTTP/2 or gRPC can prioritize control frames and heartbeats ahead of bulk streams.

**2. Congestion control: CUBIC vs BBR.**

| Property | CUBIC (default) | BBR |
| :--- | :--- | :--- |
| Primary signal | Packet loss | Delivery rate + min RTT |
| Queue behavior | Fills router buffers | Targets BDP (low bloat) |
| 0.1% random loss | Throughput collapses | Sustains line rate |
| Requires `fq`? | No | Yes (EDT pacing) |

CUBIC treats *every* drop as congestion, collapsing over lossy WAN/wireless hops while filling router queues. Bottleneck Bandwidth and Round-trip propagation time (**BBR**) models bottleneck delivery rate and minimum RTT, spacing packets via Earliest Departure Time (EDT) in the `fq` qdisc ([Chapter 11](11-network-rx-tx-path-napi-and-steering.md)):

```bash
sysctl -w net.core.default_qdisc=fq
sysctl -w net.ipv4.tcp_congestion_control=bbr
# Per-socket (no root if in tcp_allowed_congestion):
# setsockopt(fd, IPPROTO_TCP, TCP_CONGESTION, "bbr", 3)
```

> **Late-2026 reality:** Mainline Linux (6.12 / 6.18 / 7.3 LTS and 7.4) still defaults to **BBRv1** in `tcp_bbr`. **BBRv3**—adding Explicit Congestion Notification (ECN) handling, improved CUBIC fairness, and refined loss modeling—is deployed widely inside Google's WAN and userspace QUIC stacks, yet remains maintained out-of-tree in `google/bbr` (requiring patched/custom kernels while upstream review continues). Never assume `tcp_congestion_control=bbr` on a stock kernel gives you BBRv3.

**3. Connection-lifecycle sysctls that pay off:**

| Knob | Default | Production Guidance |
| :--- | :--- | :--- |
| `tcp_slow_start_after_idle` | `1` | Set `0` for RPC/DB pools |
| `tcp_fastopen` | `1` | `3` (client + server TFO) |
| `tcp_tw_reuse` | `2` | `1` or `2` (outgoing only) |
| `ip_local_port_range` | `32768 60999` | Widen to `1024 65535` |

- `tcp_slow_start_after_idle = 0` stops Linux from resetting `cwnd` to the Initial Congestion Window (IW10) after one Retransmission Timeout (RTO) of idleness—a free win for pooled internal links.
- **`TCP_DEFER_ACCEPT`** avoids waking the listener until the first payload byte arrives; **TCP Fast Open (TFO)** carries data in the SYN via a cached cookie.
- **Never set `tcp_tw_recycle`**—it broke Network Address Translation (NAT) clients and was removed in Linux 4.12. For egress proxies binding a source IP before `connect()`, set **`IP_BIND_ADDRESS_NO_PORT`** to defer port selection until `connect()`, restoring 4-tuple uniqueness (~28k → virtually unlimited connections per source IP).

### 3.4 Scaling to C10M, Accept Queues & UDP/QUIC

**The two-queue handshake.** Every listening socket owns two bounded queues:
1. **SYN queue** (`tcp_max_syn_backlog`): holds half-open connections awaiting the final ACK. Under SYN floods, `tcp_syncookies = 1` avoids dropping (`TcpExtTCPReqQFullDrop`).
2. **Accept queue** (`min(listen(backlog), net.core.somaxconn)`, where `somaxconn` defaults to `4096` since Linux 5.4, up from `128`): holds established connections waiting for `accept4()`. When full, Linux **silently drops the final ACK** (`ListenOverflows`, `ListenDrops`) so the client retries; setting `tcp_abort_on_overflow = 1` returns an immediate `RST` so load balancers fail over cleanly.

**`SO_REUSEPORT` (shared-nothing C10M).** One shared listen socket forces cross-core lock contention and thundering herds. `SO_REUSEPORT` (set *before* `bind()`, same effective UID) gives each core its own listen socket, accept queue, `epoll` loop, and Non-Uniform Memory Access (NUMA)-local memory ([Chapter 04](../01-hardware-and-memory/04-allocators-fragmentation-and-numa.md)):

```text
  Shared Listener            SO_REUSEPORT (Shared-Nothing)
  ┌─────────────┐            ┌────┐  ┌────┐  ┌────┐
  │ 1 accept q  │ (lock!)    │ q0 │  │ q1 │  │ q2 │
  └──────┬──────┘            └──┬─┘  └──┬─┘  └──┬─┘
     ┌───┼───┐                  │       │       │
    T0  T1  T2                 T0      T1      T2
  (thundering herd)         (pinned core, own epoll)
```

Nginx, Envoy, HAProxy, Netty native, and ScyllaDB/Seastar all build on this pattern. With `SO_ATTACH_REUSEPORT_EBPF` (`BPF_PROG_TYPE_SK_REUSEPORT` + `bpf_sk_select_reuseport`), an extended Berkeley Packet Filter (eBPF) program routes connections straight to the core handling their Receive Side Scaling (RSS) queue ([Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)). Beyond accept queues, four ceilings guard C10M:

| Ceiling | Symptom | Primary Lever |
| :--- | :--- | :--- |
| Open FDs | `EMFILE` on `accept` | `nofile` ulimit, `fs.nr_open` |
| Ephemeral ports | `EADDRNOTAVAIL` | `ip_local_port_range`, `NO_PORT` |
| Conntrack table | Silent drops (`dmesg`) | `nf_conntrack_max` or bypass |
| Kernel RAM | OOM at millions of FDs | ~few KiB per socket + epoll |

**UDP, GSO/GRO & QUIC.** UDP has no flow control or retransmit: overflowing `sk_rcvbuf` permanently drops datagrams (`UdpRcvbufErrors`, alongside `UdpInErrors`, `UdpSndbufErrors`, `UdpNoPorts`, `UdpInCsumErrors`). Connected UDP sockets match on the full 4-tuple, enabling per-connection `SO_INCOMING_CPU` and busy polling.

Historically, QUIC trailed TCP on Linux because one `sendmsg()` per 1200-byte packet cost ~100k syscalls/sec per Gbps. Three mechanisms closed that gap:

```text
  1. sendmmsg() / recvmmsg() -> batch N datagrams/syscall
  2. UDP_SEGMENT (UDP GSO)   -> 1 sendmsg(60 KB) sliced
                                into 50 x 1200 B frames
  3. UDP_GRO                 -> merge same-flow frames
                                into 1 recvmsg + cmsg len
```

Paired with `SO_TXTIME` and `fq`, userspace QUIC matches kernel TCP pacing.

> **Late-2026 QUIC status:** Mainstream HTTP/3 deployments (`quiche`, `ngtcp2`, `quinn`, `msquic`, Netty QUIC) still run in userspace over UDP, while an **official in-kernel Linux QUIC implementation** (led by Xin Long) has advanced cleanly into the networking tree targeting **Linux 7.5**—enabling kernel protocols like SMB and NFS to speak QUIC natively over UDP.

---

## 4. In Production & Live Inspection

**What real internet fleets look like.** Cloudflare's fleet study (~84M HTTP req/s, ~70% TCP) highlights two sobering numbers: the **median TCP connection sends just 12 packets** (~4.8 KB on HTTP/1.x, 6 KB on HTTP/2) and lives **4.7 seconds**, whereas the **mean lifetime is 96 seconds**. Handshake latency and Initial Congestion Window (IW10) drive 30–40% of short-flow latency, while the long-lived tail sizes your connection tables and epoll memory. Their BBR telemetry also showed median `cwnd` at slow-start exit around ~464 KB against ~77 KB estimated BDP (BBR intentionally probes above BDP), with Path Maximum Transmission Unit (MTU) at 1500 B for p50/p90.

**Real fleet defaults & zero-copy frontier:**
- **Edge & CDN (Cloudflare, Fastly):** BBR + `fq`, `SO_REUSEPORT` sharding, eXpress Data Path (XDP) DDoS drops, userspace QUIC.
- **Hyperscalers (Meta, Google):** Pinned threaded NAPI, `tcp_notsent_lowat` tuned low, kernel TLS (kTLS) + `sendfile()`.
- **AI clusters (`devmem TCP`, Linux 6.12+):** NIC header-split DMAs payload straight into GPU `dmabuf` memory while headers traverse normal TCP (`MSG_SOCK_DEVMEM`, recycled via `SO_DEVMEM_DONTNEED`), cutting host memory/PCIe copies—at the cost of opaque payloads (no loopback, software checksums, or `tcpdump` body inspection). Userspace zero-copy receive (`zcrx`) is covered in [Chapter 13](13-io-uring-and-modern-async-io.md).

**The "Which Queue Dropped It?" Debug Playbook:**

| Layer | Counter / Inspection | Primary Lever |
| :--- | :--- | :--- |
| Accept queue | `nstat`: `ListenOverflows` | Raise `somaxconn`, `SO_REUSEPORT` |
| SYN queue | `nstat`: `TCPReqQFullDrop` | `tcp_max_syn_backlog`, syncookies |
| Socket RX | `PruneCalled`, `BacklogDrop` | Batching/GRO, reader speed, `rmem` |
| UDP socket | `nstat`: `UdpRcvbufErrors` | `UDP_GRO`, `recvmmsg()`, `rmem_max` |

Run this 60-second triage on any misbehaving Linux host:

```bash
# 1. Diff drop, prune, overflow & retransmit counters
nstat -az > /tmp/a && sleep 60 && nstat -az > /tmp/b
diff -u /tmp/a /tmp/b | grep -E 'Listen|Drop|Prune|Retran'

# 2. Check accept queue (Recv-Q = queued, Send-Q = cap)
ss -lnt

# 3. Inspect per-socket truesize, drops, cwnd, notsent
ss -tinmp 'sport = :8080'
# skmem:(r<truesize>,rb<rcvbuf>,...,bl<backlog>,d<drops>)
#   r / payload_read -> your live scaling_ratio
#   d>0              -> socket dropped packets
#   low cwnd, 0 retr -> app-limited (not network)
#   hi notsent+cwnd  -> TX completion or qdisc stall

# 4. Inspect active TCP tuning & UDP buffer errors
sysctl net.ipv4.tcp_rmem net.ipv4.tcp_wmem \
       net.ipv4.tcp_congestion_control \
       net.ipv4.tcp_slow_start_after_idle
netstat -su | grep -E 'receive errors|buffer errors'

# 5. Pinpoint exact kernel drop call sites (Ch 14 & Ch 18)
dropwatch -l kas
perf stat -e skb:kfree_skb -a sleep 5
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **The two classic `epoll` bugs:**
  1. *Closed-but-`dup()`'d FD:* An FD stays registered in `epoll` until **every** duplicate or `fork()`ed reference closes. Always call `EPOLL_CTL_DEL` before `close()`.
  2. *Use-after-free on `epoll_data.ptr`:* Freeing a `Connection*` on `EPOLLHUP` while another thread holds a harvested event pointing to it corrupts memory. Use generation counters or deferred Read-Copy-Update (RCU) reclamation ([Chapter 09](../02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md)).
- **`SO_REUSEPORT` restart drop:** Closing one socket in a `SO_REUSEPORT` group moves the last socket into the vacated slot and drops connections queued inside the closing accept queue. Zero-downtime reloads must stop accepting and drain before closing.
- **Tuning backfires:** Hardcoding `SO_RCVBUF` kills autotuning; setting `TCP_QUICKACK` once silently expires; disabling GRO helps tiny RPCs but can quadruple CPU on 10 Gbps bulk transfers.
- **Why Linux refuses TCP Offload Engines (TOE) & when not to bypass:** Linux offloads *stateless* work (checksums, TSO/GSO, GRO, RSS) while keeping the TCP state machine in software—NIC firmware stacks suffer fixed connection tables, unpatchable congestion/security bugs, and break netfilter/eBPF. Likewise, kernel bypass (Data Plane Development Kit (DPDK) / `AF_XDP`, [Chapter 15](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md)) sacrifices TCP, `tcpdump`, cgroups, and kTLS for single-digit microseconds. Prove the kernel stack—not a mis-sized queue—is your bottleneck first.

---

## 6. 60-Second Cheat Sheet

- **`sk_rcvbuf` bills `truesize`, not payload:** 100-byte frames cost ~2,600 B each, shrinking a 2 MiB budget to ~80 KiB of payload; fix with batching/GRO, not giant fixed buffers.
- **Avoid hardcoding `SO_RCVBUF`:** It locks out `tcp_moderate_rcvbuf` autotuning and doubles the requested size; let `tcp_rmem`/`tcp_wmem` track each connection's BDP.
- **`epoll` is `O(log N)` edit, `O(ready)` wait:** `rbr` red-black tree + `rdllist` pushed from `sk_data_ready()`; `EPOLLET` requires `O_NONBLOCK` + drain-to-`EAGAIN`, and `epoll` rejects regular disk files (`EPERM`).
- **Eliminate the 40 ms stall:** Set `TCP_NODELAY` on both ends, coalesce writes (`writev`), set `tcp_slow_start_after_idle = 0`, and cap `TCP_NOTSENT_LOWAT` for HTTP/2 and gRPC.
- **CUBIC vs BBR:** CUBIC reacts to loss and fills queues; BBR paces at BDP via `fq` qdisc. Mainline Linux still ships BBRv1; BBRv3 remains out-of-tree (`google/bbr`).
- **Scale accepts cleanly:** Watch `ListenOverflows` (`min(backlog, somaxconn)`), shard per core with `SO_REUSEPORT` (+ eBPF RSS steering), and never use removed `tcp_tw_recycle`.
- **Modern UDP & QUIC:** `UDP_SEGMENT` (GSO), `UDP_GRO`, and `recvmmsg()` break UDP's syscall wall; userspace QUIC runs HTTP/3 today while in-kernel Linux QUIC targets 7.5.
- **Debug by diffing queues:** Run `nstat -az` diffs, `ss -lnt`, and `ss -tinmp` (`skmem` `d>0`) before touching a single sysctl.

---

**Previous:** [11. Network RX/TX Path, NAPI & Packet Steering](11-network-rx-tx-path-napi-and-steering.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [13. io_uring & Modern Async I/O](13-io-uring-and-modern-async-io.md)
