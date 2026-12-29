[← Reading Docs Index](README.md) · Masterclass 04 · Late-2026 Edition

# Networking Engineering Masterclass: Wire to AI Fabrics

> **Staff-level networking is a routing problem, not memorization.** Build a crisp mental map from Ethernet frames, TCP/QUIC, DNS, and Post-Quantum TLS (`X25519MLKEM768`) up through BGP, Anycast CDNs, L4/L7 load balancers, Cloud VPCs, Clos fabrics, AI cluster RoCEv2/UEC 1.0, and JVM networking — so any production latency cliff maps to its exact layer in one hop.

*(Deep Linux kernel NAPI/socket queues and DPDK/`AF_XDP` live in [OS Fundamentals Ch 11–15](../os-fundamentals/README.md); Kubernetes CNI & Gateway API live in [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md).)*

## Table of Contents

- [Module 1: Wire to Packet — Encapsulation, Link Layer, IP, NAT & IPv6](#module-1-wire-to-packet-encapsulation-link-layer-ip-nat-ipv6)
- [Module 2: Transport Layer — TCP Lifecycle, Reliability, Congestion Control & UDP](#module-2-transport-layer-tcp-lifecycle-reliability-congestion-control-udp)
- [Module 3: Naming, TLS 1.3, Post-Quantum Crypto & QUIC](#module-3-naming-tls-13-post-quantum-crypto-quic)
- [Module 4: Application & Wire Protocols — HTTP, gRPC, Realtime & Messaging](#module-4-application-wire-protocols-http-grpc-realtime-messaging)
- [Module 5: Internet Scale — BGP, Anycast CDNs & L4/L7 Load Balancing](#module-5-internet-scale-bgp-anycast-cdns-l4l7-load-balancing)
- [Module 6: Cloud VPCs, Service Meshes & Dataplane Architecture](#module-6-cloud-vpcs-service-meshes-dataplane-architecture)
- [Module 7: Datacenter Fabrics (Clos/ECMP) & AI Cluster Networking](#module-7-datacenter-fabrics-closecmp-ai-cluster-networking)
- [Module 8: Tail Latency, Network Security, Java Networking & Debugging Playbook](#module-8-tail-latency-network-security-java-networking-debugging-playbook)

---

# Module 1: Wire to Packet — Encapsulation, Link Layer, IP, NAT & IPv6

The 7-layer OSI chart is pedagogy—Layers 5 and 6 have no real implementations. Production systems run the 4-layer TCP/IP stack (RFC 1122), and its value is a **bisection coordinate system**: cutting a production outage search space in half in under a minute.

## 1.1 Encapsulation, Framing & Demultiplexing

Each layer treats the layer above as opaque payload and prepends metadata carrying a **demultiplexing key** for its peer:

```text
  App payload: 512 B JSON (e.g. Stripe charge POST)
    │  HTTP/2 HEADERS+DATA (9 B×2 + 120 B HPACK) → 650 B
    ▼
  ┌────────┬──────────────────────────────┬────────────┐
  │TLS 1.3 │ encrypted HTTP/2 + 1 B type  │ 16 B AEAD  │
  │  5 B   │           651 B              │  auth tag  │
  └────────┴──────────────────────────────┴────────────┘
    │  672 B written to TCP byte stream
    ▼
  ┌────────┬───────────────────────────────────────────┐
  │  TCP   │ 20 B fixed + 12 B timestamps (RFC 7323)   │
  │  32 B  │ demux: 4-tuple (srcIP,srcP,dstIP,dstP)    │
  └────────┴───────────────────────────────────────────┘
    │  704 B segment (IP Protocol = 6)
    ▼
  ┌────────┬───────────────────────────────────────────┐
  │  IPv4  │ 20 B fixed, DF=1, TTL=64, hdr checksum    │
  └────────┴───────────────────────────────────────────┘
    │  724 B packet (EtherType = 0x0800)
    ▼
  ┌────────┬──────────────────────────────┬────────────┐
  │ Ether  │ dst=next-hop MAC, src=ourMAC │ 4 B FCS    │
  │  14 B  │         724 B payload        │  (CRC-32)  │
  └────────┴──────────────────────────────┴────────────┘
    │  742 B frame + 8 B preamble/SFD + 12 B IFG = 762 B
    ▼  on-wire efficiency: 512 ÷ 762 = 67.2%
```

- **Overhead math**: A 512 B microservice request spends 32.8% of wire time on envelopes. Full 1500 B Ethernet segments carry 1448 B of TCP payload (`1500 − 20 IP − 32 TCP+TS`) in 1538 wire bytes (**94.1%** efficiency). Jumbo frames (9001 B default in AWS VPCs) reach **99.0%** and cut packets/sec by **6.2×**, saving per-packet CPU work.
- **TCP has zero framing**: TCP delivers an ordered byte stream, not your `write()` boundaries (Nagle, TCP Segmentation Offload (TSO), and Generic Receive Offload (GRO) merge/split writes freely). Upper protocols must frame explicitly—Transport Layer Security (TLS, 5 B), HTTP/2 (9 B), gRPC (5 B), Kafka (4 B length prefix). Two parsers disagreeing on framing (`Content-Length` vs `Transfer-Encoding`) causes **HTTP request smuggling**.
- **At every router hop**: L2 MACs and Frame Check Sequence (FCS) are stripped and rewritten for the next hop; IP Time To Live (TTL) decrements by 1 and IPv4 header checksum recomputes. IPs and L4 headers stay intact unless a middlebox (NAT/proxy) intervenes.
- **End-to-end principle**: Ethernet CRC-32 is stripped hop-by-hop and TCP's 16-bit checksum lets ~1 in 65,536 corrupted packets slip past; durable correctness requires application-level AEAD/CRC32C and idempotency keys.

## 1.2 Ethernet Switching, VLANs, ARP & NDP

An Ethernet switch learns `src_mac → port` in its Content Addressable Memory (CAM) / Forwarding Database (FDB) table (~300 s aging) and floods broadcast, multicast, or unknown-unicast frames out every port in that Virtual LAN (VLAN).

- **Unicast flooding**: If switch CAM aging (300 s) is shorter than hosts' ARP cache timeout (4 h on legacy gear), a quiet receiver (passive DB replica, syslog sink) ages out of the FDB while peers still unicast to it—flooding its traffic across the entire VLAN.
- **Broadcast domains & loops**: Full-duplex killed collision domains, but broadcast cost is O(N) per host and O(N²) segment-wide—cap L2 segments at `/24`–`/23` (~250–1,000 hosts). Because Ethernet has **no TTL**, a physical loop doubles frames (`2^h`) in microseconds and kills the switch CPU. Rapid Spanning Tree Protocol (RSTP, 0.1–2 s vs classic STP's 30–50 s blackout) blocks redundant links; modern datacenters eliminate L2 loops with L3 Clos fabrics + **EVPN-VXLAN**.
- **802.1Q VLANs, VXLAN & LACP**: An 802.1Q tag adds 4 bytes (`TPID 0x8100` + 12-bit VID = 4,094 VLANs, max frame 1518 → 1522 B). Virtual Extensible LAN (VXLAN, RFC 7348) wraps L2 inside UDP/4789 with a 24-bit VNI (**16.7 M** segments, **50 B** IPv4 overhead) and hashes the inner 5-tuple into the outer UDP source port for underlay Equal-Cost Multi-Path (ECMP) spread. Link Aggregation Control Protocol (LACP, 802.1AX) hashes per flow (`hash(5-tuple) mod N`), so a 4×25G bond still caps **one** TCP/gRPC connection at 25G (use `xmit_hash_policy=encap3+4` for VXLAN nodes).
- **Address Resolution Protocol (ARP)** (RFC 826) resolves IPv4 → MAC via unauthenticated L2 broadcast. Linux tracks entries via Neighbor Unreachability Detection (NUD: `INCOMPLETE → REACHABLE → STALE → DELAY → PROBE`). Exceeding `net.ipv4.neigh.default.gc_thresh3` (default **1024**) triggers `neighbour: arp_cache: neighbor table overflow!`—a frequent Kubernetes node outage that looks like DNS failure (raise `gc_thresh1/2/3` to `8192/32768/65536` for both IPv4 and IPv6).
- **Gratuitous ARP (GARP)** (`SPA == TPA`) announces VIP failovers so peers update cached MACs immediately instead of waiting 15–45 s for `REACHABLE` expiry (VRRP improves this by migrating a virtual MAC). Public cloud VPCs ignore GARP; VIP failover requires hypervisor API updates (which also makes ARP spoofing impossible in cloud VPCs).
- **IPv6 Neighbor Discovery Protocol (NDP)** replaces ARP broadcasts with ICMPv6 sent to solicited-node multicast (`ff02::1:ffXX:XXXX`), removing O(N) broadcast interrupts. Blocking ICMPv6 breaks address resolution itself.

## 1.3 MTU, MSS & Path MTU Discovery (PMTUD) Blackholes

**Maximum Transmission Unit (MTU)** is the largest L3 packet a link carries; **Maximum Segment Size (MSS)** is the largest TCP payload announced in the SYN (`MTU − IP − TCP` = 1460 B IPv4, 1448 B with timestamps).

| Path / Tunnel | Link MTU | Overhead | Effective v4 MSS (w/ TS) |
|---|---:|---:|---:|
| Standard Ethernet | 1500 B | 0 B | 1448 B |
| VXLAN / Geneve (v4) | 1450 B | 50 B | 1398 B |
| WireGuard default | 1420 B | 60–80 B | 1368 B |
| IPv6 floor / AWS VPC | 1280 / 9001 B | — | 1228 / 8949 B |

**Classic production failure**: A Spring Boot service passes `/health` (212 B) and `GET /orders/1` (1 KB), yet `GET /orders?all` hangs 30 s and returns 504—while `ss` shows `ESTABLISHED`:

```text
  Spring Client       Firewall (no ICMP)     API Server
  MTU 1500             link MTU 1450          MTU 1500
    │── SYN / GET /orders?all (small) ──────────►│ OK
    │                                            │
    │                 ┌── 1500 B resp (DF=1) ────│
    │                 │ TOO BIG → drop + emit
    │                 │ ICMP Type 3 Code 4 (1450)
    │                 │   ✂ dropped by firewall!
    │                 │
    │ (waits 30 s →   │ server retransmits 1500 B
    │  504 / timeout) │ 200ms, 400ms, 800ms... drop
```

- **Modern trigger**: Hybrid post-quantum TLS (`X25519MLKEM768`) adds a 1,184 B key share, pushing `ClientHello` to ~1,700 B and triggering dormant MTU blackholes on packet 1.
- **Fixes (ranked)**: (1) Permit ICMP Type 3 Code 4 and ICMPv6 Type 2 (Packet Too Big); (2) TCP MSS clamping on tunnel gateways (`iptables -t mangle -A FORWARD -p tcp --syn -j TCPMSS --clamp-mss-to-pmtu`); (3) sender-side Packetization-Layer PMTUD (`sysctl -w net.ipv4.tcp_mtu_probing=1`); (4) QUIC's built-in 1200 B floor + upward probing (RFC 8899).

## 1.4 IPv4 Subnetting, Longest Prefix Match, NAT & IPv6

- **Classless Inter-Domain Routing (CIDR) & Longest Prefix Match (LPM)**: Prefix `/p` holds `2^(32−p)` addresses; block size in the active octet is `256 − mask_octet` (e.g. `/20` → `256 − 240 = 16`, so `10.42.68.200` lies in `10.42.64.0/20`). Cloud VPCs reserve 5 IPs/subnet on AWS/Azure (4 on GCP). Routers compile the control-plane **Routing Information Base (RIB)** into the data-plane **Forwarding Information Base (FIB)** (hardware Ternary Content-Addressable Memory (TCAM) or Linux `fib_trie`), always picking the **longest matching prefix** regardless of metric.
- **Fragmentation & `mtr` traps**: Losing 1 of `n` fragments kills the whole datagram (`loss = 1 − (1−p)^n`); non-first fragments lack L4 ports (breaking ECMP, firewalls, and NAT); 16-bit IPv4 IDs wrap in <1 s at 10 Gb/s (RFC 4963). IPv6 forbids router fragmentation. In `mtr`/`traceroute`, middle-hop loss with 0% loss at the destination is router ICMP rate-limiting, not packet loss—probe through firewalls with `traceroute -T -p 443`.
- **NAT, SNAT, CGNAT & Conntrack Exhaustion**: Network Address Translation (NAT) rewrites source IP, source port, IPv4 checksum, and TCP/UDP pseudo-header checksum, storing dual 5-tuples in Linux `nf_conntrack` (~320 B/entry). The scarce resource is unique **reply tuples per `(external_IP, dst_IP, dst_port)`**:

```text
  Linux default ephemeral ports : 32768..60999 = 28,232
  conntrack TCP TIME_WAIT hold  : 120 s
  Max sustained new conns/s to ONE API endpoint:
      28,232 ÷ 120 s ≈ 235 new conns/s  (per egress IP)
```

- **Cloud ceilings & idle drops**: AWS NAT Gateway caps at **55,000** concurrent conns per destination per IP (×8 IPs = 440k) and **silently reaps idle flows at 350 s** (GCP Cloud NAT defaults to 64 ports/VM). Set HikariCP `maxLifetime` and Reactor Netty `maxIdleTime` strictly **below 350 s** so pools never hand out dead sockets.
- **Kubernetes NAT bugs**: (1) Concurrent `A` + `AAAA` UDP queries from one source port race in `nf_conntrack`, dropping one (`conntrack -S` → `insert_failed` > 0) and producing a flat **5000 ms** DNS p99.9—fix with `options single-request-reopen`, `--random-fully`, `ndots:2`, or **NodeLocal DNSCache**. (2) A pod calling its own external LB VIP gets `RST` unless the NAT supports **hairpinning** (SNAT + DNAT). (3) Fix exhaustion by pooling connections, routing pod IPs natively (or using `100.64.0.0/10` Carrier-Grade NAT (CGNAT) secondary CIDRs), adding NAT IPs, or adopting IPv6.
- **NAT Traversal**: Session Traversal Utilities for NAT (**STUN**, RFC 8489) discovers public `IP:port` and punches holes through Endpoint-Independent NATs, but fails on symmetric (Address+Port-Dependent) NATs. Traversal Using Relays around NAT (**TURN**, RFC 8656) relays media past symmetric NATs (~15–20% internet / 60–70% corporate WebRTC). Interactive Connectivity Establishment (**ICE**, RFC 8445) gathers, pairs, probes, and nominates `host > srflx > relay`:

```text
  Peer A (behind NAT)              Peer B (behind NAT)
    ├─ 1. STUN → learn public srflx IP:port (punches hole)
    ├─ 2. Exchange candidates via WebSocket / SDP
    ├─ 3. ICE connectivity checks: host > srflx > relay
    └─ 4. Symmetric NAT? Fallback to TURN relay (UDP/443)
```
- **IPv6 & Happy Eyeballs**: 128-bit space, fixed 40 B header (no checksum, no router fragmentation, 20-bit Flow Label for ECMP), `/64` standard subnet (rate-limit `/64`, not `/128`, due to RFC 8981 rotating privacy addresses), and **Stateless Address Autoconfiguration (SLAAC)** via Router Advertisements + Duplicate Address Detection (DAD). With Google IPv6 traffic above 50%, **IPv6-mostly** (DHCPv4 Option 108 + 464XLAT/NAT64/DNS64) retires IPv4 incrementally. **Happy Eyeballs v2 (RFC 8305)** races parallel A/AAAA (50 ms resolution delay, interleaved `[v6, v4]`, 250 ms connect stagger; v3 draft adds SVCB/HTTPS RRs). *JVM gotcha*: JDK `Socket`/`HttpClient` tries addresses serially—always set an explicit connect timeout.

```text
  # Module 1 Live Debugging Deck
  tracepath -n <dst>         # pinpoint shrinking MTU hop
  ping -M do -s 1472 <dst>   # test DF=1 at 1500 B MTU
  ip route get <dst>         # real FIB LPM + cached PMTU
  ip -s neigh show | wc -l   # check ARP table vs thresh3
  conntrack -S               # watch insert_failed / drop
```

---

# Module 2: Transport Layer — TCP Lifecycle, Reliability, Congestion Control & UDP

TCP pins a ~3–4 KB kernel Transmission Control Block (TCB) per 5-tuple to turn best-effort IP datagrams into two independent, ordered, flow- and congestion-controlled byte streams.

## 2.1 TCP Lifecycle, Handshake Queues, `TIME_WAIT` & `RST`

```text
  CLIENT (Active Opener/Closer)      SERVER (Passive)
    │                                  │  LISTEN
    │── SYN (seq=C, MSS,WS,SACK,TS) ──►│  → SYN queue
    │◄─ SYN,ACK (seq=S, ack=C+1) ──────│  SYN_RCVD
    │── ACK (seq=C+1, ack=S+1) ───────►│  → Accept queue
    │  ESTABLISHED (1 RTT ahead)       │  ESTABLISHED
    │          ... data ...            │
    │── FIN (seq=C+1+N) ──────────────►│  CLOSE_WAIT
    │  FIN_WAIT_1   ◄─────── ACK ──────│  (waits for app
    │  FIN_WAIT_2                      │   to close())
    │               ◄─────── FIN ──────│  LAST_ACK
    │── ACK ──────────────────────────►│  CLOSED
    │  TIME_WAIT (2×MSL; Linux 60 s)   │
    ▼  CLOSED                          ▼
```

- **Sequence & option rules**: `SYN` and `FIN` each consume 1 sequence number. Initial Sequence Numbers (RFC 6528) combine a 4 µs monotonic clock + SipHash(4-tuple, boot secret) to stop spoofing while keeping wrap ordering. **Window Scale and SACK are negotiated only in SYN/SYN-ACK**—a middlebox stripping `WScale` caps that connection at 64 KB forever.
- **Two handshake queues**: Both the SYN queue (half-open) and Accept queue (`ESTABLISHED` awaiting `accept()`) are bounded by `min(listen_backlog, net.core.somaxconn) + 1` on modern Linux (`tcp_max_syn_backlog` is only a secondary flood heuristic). Java `ServerSocket` defaults to backlog **50** (Tomcat **100**)—set explicitly! Accept-queue overflow silently drops the client's 3rd ACK (`tcp_abort_on_overflow=0`), causing 1 s / 3 s / 7 s connect stalls with zero app logs (`ss -tlnp` shows `Recv-Q > Send-Q`; `nstat` bumps `TcpExtListenOverflows`).
- **SYN floods & SYN cookies**: Holding a 4,096-slot SYN queue full for ~63 s (`tcp_synack_retries=5`) takes only ~65 SYN/s. `net.ipv4.tcp_syncookies=1` (overload-only) encodes an 8-bit minute epoch + 24-bit SipHash MAC + MSS index into the server ISN statelessly; keep `tcp_timestamps=1` so Linux stashes `WScale`/SACK inside the timestamp echo. At scale, eBPF/XDP SYN proxies validate cookies at the NIC driver.
- **Why `TIME_WAIT` exists (2× Maximum Segment Lifetime (MSL); hardcoded 60 s in Linux)**: (1) stay alive to re-ACK a retransmitted FIN if our final ACK was lost; (2) quarantine the 4-tuple so delayed packets from the old connection cannot corrupt a new incarnation. Only the **active closer** pays `TIME_WAIT`: a client/proxy opening short-lived connections to one VIP hits `28,232 ÷ 60 s ≈ 470 new conns/s` (`EADDRNOTAVAIL`).
- **Fixing `TIME_WAIT` exhaustion (ranked)**: Pool/keep-alive connections; let the server close first (`TIME_WAIT` on a fixed listening port cannot exhaust ephemeral ports); widen `ip_local_port_range`; set `tcp_tw_reuse=1` (outbound only, requires timestamps). **Never** use `tcp_tw_recycle` (removed in Linux 4.12; blackholed NAT clients via per-IP timestamp cache) or `SO_LINGER(on, 0)` (sends `RST` and discards unsent send-buffer bytes).

| Symptom / State | Root Cause | Live Check | Production Fix |
|---|---|---|---|
| Growing `CLOSE_WAIT` | Your app leaks `close()` | `ss -tanp state close-wait` | Fix try-with-resources / drain |
| Growing `FIN_WAIT_2` | Peer app leaks `close()` | `ss -tan state fin-wait-2` | Lower `tcp_fin_timeout` (not TW!) |
| `ECONNREFUSED` / `RESET` | No listener / abrupt `RST` | `nstat` `TCPAbortOn*` | Verify pod port / idle order |
| Read hangs ~15 min | Half-open (`tcp_retries2=15`) | `ss -tin` `timer:(on,...)` | `TCP_USER_TIMEOUT` + heartbeats |

Stock TCP keepalive waits **7,875 s** before declaring a peer dead—useless behind a 350 s AWS NLB. Always order timeouts `client_pool_idle < middlebox_idle < server_keepalive`, set `TCP_USER_TIMEOUT` (e.g. 30 s) on Netty epoll, and run app heartbeats (HTTP/2 `PING`, HikariCP `keepaliveTime`).

## 2.2 Reliability, Flow Control & Loss Recovery

TCP runs two independent windows over one 32-bit byte stream: `effective_window = min(cwnd, rwnd)`. Receive window (`rwnd`) is receiver memory backpressure; congestion window (`cwnd`) is sender network capacity.

```text
  SENDER BYTE STREAM
  ┌──────────┬──────────────┬──────────┬────────────────┐
  │  ACKed   │  in flight   │  usable  │  cannot send   │
  └──────────┴──────────────┴──────────┴────────────────┘
             ▲              ▲          ▲
          SND.UNA        SND.NXT    SND.UNA + min(cwnd,
                                                  rwnd)
```

- **Window scaling & zero-window probes**: `WScale` shifts the 16-bit window up to `2^14` (1 GiB). Calling `setsockopt(SO_RCVBUF)` disables Linux autotuning (`tcp_moderate_rcvbuf=1`) and freezes `WScale` if called after `connect()`. (`tcp_adv_win_scale` is obsolete since Linux 6.6; kernels now measure per-socket `scaling_ratio`.) When a slow consumer fills its buffer (`rwnd = 0`), a lost pure-ACK window update would deadlock forever—so the sender arms the **persist timer** (`timer:(persist,...)` in `ss`) and sends 1-byte window probes. Keep `tcp_timestamps=1` for Protection Against Wrapped Sequence numbers (**PAWS**): at 10 Gb/s the 32-bit sequence space wraps in **3.44 s**.
- **Loss recovery ladder (cheapest → costliest)**:
  1. **Cumulative ACK + Selective Acknowledgment (SACK, RFC 2018) + Duplicate-SACK (D-SACK, RFC 2883)**: Up to 3 SACK blocks (with 12 B timestamps) pinpoint exact holes in 1 RTT; D-SACK reports duplicate arrivals so Linux undoes spurious cuts and adapts `tcp_reordering` (up to 300).
  2. **RACK-TLP (RFC 8985) + PRR (RFC 9937)**: Modern Linux replaces dupACK counting (`DupThresh=3`) with **Recent ACK (RACK)**—declaring segment `S` lost when a later segment is delivered and `now − S.xmit_ts > reo_wnd` (handles reordering and lost retransmissions). **Tail Loss Probe (TLP)** fires at `PTO = 2×SRTT` (`+ 200 ms` if 1 pkt out) to probe the last packet of an RPC, cutting RTOs ~15% and triggering fast recovery via Proportional Rate Reduction (PRR).
  3. **Retransmission Timeout (RTO)**: Jacobson/Karels (`RTO = SRTT + 4×RTTVAR`, Linux floor **200 ms**, exponential backoff; Karn's rule ignores retransmitted RTT samples without timestamps). Collapses `cwnd → 1 MSS`.
- **Nagle + Delayed ACK = 40 ms stall**:

```text
  Sender (Nagle ON)              Receiver (Delayed ACK)
  t=0.0ms write(hdr 120B) ─seg1─► arrives; quickack spent;
  t=0.1ms write(body 900B)        arms ato = 40 ms timer
          unACKed + <MSS → HELD   (200 ms on Windows)
  t=40ms  ◄────────── ACK 121 ─── delack timer fires
  t=41ms  ─seg2 (900B)──────────► request now complete
```

  Fix: coalesce writes (`writev` / buffer), then enable `TCP_NODELAY` (default on in Netty/Tomcat, **off** in raw `java.net.Socket`).
- **Head-of-Line (HOL) blocking**: Out-of-order segments sit in the kernel OFO queue invisible to the app until the hole fills—stalling every HTTP/2 stream sharing one TCP connection. Set `TCP_NOTSENT_LOWAT` (e.g. 128 KiB) to stop sender-side bufferbloat from breaking HTTP/2 prioritization.

## 2.3 Congestion Control, BDP Math & Production Tuning

Without congestion control, retries fill bottleneck links with duplicates until goodput collapses to zero (the network twin of a microservice retry storm).

```text
  delivery  ┌──────────────────────── BtlBw (bottleneck)
    rate    │    ╱ │
            │  ╱   │   BBR paces here (inflight = BDP)
            └──────┴──────────────────► inflight
                  BDP
   RTT      │                   ╱  ← CUBIC fills buffer
            │─────────────────┬╱     until tail drop
            └─────────────────┴───────► inflight (bloat!)
                              BDP
```

- **Slow Start & AIMD**: New flows start at Initial Window **IW10** (~14.6 KB), doubling per RTT until loss or HyStart++ detects RTT rise (**set `tcp_slow_start_after_idle=0`** so pooled RPCs do not reset `cwnd` to IW10 after idle gaps!). In congestion avoidance, **Additive Increase Multiplicative Decrease (AIMD)** guarantees convergence (`d_n = b^n · d_0 → 0`). The **Mathis equation** exposes loss-based ceilings: `BW ≈ (MSS × 1.22) ÷ (RTT × √p)`—at 180 ms RTT and 0.01% loss, Reno caps at **7.85 Mb/s** per flow.

| Algorithm | Signal | Mechanics & Trade-off | Linux Status |
|---|---|---|---|
| **CUBIC** (RFC 9438) | Packet drop | `W(t)=C(t−K)³+W_max` (`β=0.7`); fast WAN recovery, causes bufferbloat | Mainline default |
| **BBRv1** | Delivery rate + minRTT | Paces (`sch_fq`) at `BtlBw×RTprop`; 2×BDP cap hurts CUBIC in shallow buffers | Mainline `tcp_bbr` |
| **BBRv3** | Rate + RTT + loss/ECN | Adds `LossThresh=2%`, `β=0.7`, `15%` headroom, `REFILL`, gentler `ProbeRTT` | Out-of-tree `google/bbr` |
| **DCTCP / L4S** | ECN mark fraction | Cuts `cwnd` by `α/2`; ~1 ms queues via DualQ (`sch_dualpi2` in 6.17+) | DC / ISP rollout |

- **Bufferbloat & AQM**: Loss-based flows fill deep router buffers until drops occur, inflating loaded latency to hundreds of ms while SNMP shows 0% loss (always test with a ping *during* load). Fix at the sender with Bottleneck Bandwidth and Round-trip propagation time (**BBR**), or at the bottleneck with Active Queue Management (**FQ-CoDel** prioritizes sparse flows like DNS and drops by sojourn time > 5 ms, or **Explicit Congestion Notification (ECN)** / L4S).
- **Exact Bandwidth-Delay Product (BDP) & buffer math**: `BDP = (BW × RTT) ÷ 8`. A single TCP flow can never exceed `W ÷ RTT`:

```text
  Iowa → Marseille: RTT = 121 ms, effective rwnd = 4 MiB
    Ceiling = (4 × 1024 × 1024 × 8) ÷ 0.121 s = 277 Mb/s
    (Cloudflare measured 276 Mb/s on a multi-Gb/s link!)

  Cross-region 10 Gb/s, 70 ms RTT:
    BDP = (10e9 × 0.070) ÷ 8 = 87.5 MB
    Target tcp_rmem[2] & tcp_wmem[2] ≥ 2 × BDP (≈ 192 MiB)
    Audit: fat_flows × window × 2 ≪ tcp_mem[1] × 4096 B
```

- **Live `ss -tin` triage**: Read limiter flags in order—`rwnd_limited` (raise peer `tcp_rmem` or fix slow reader) → `sndbuf_limited` (raise `tcp_wmem`) → `app_limited` (app bottleneck) → `rtt − minrtt` large (bufferbloat) → `bytes_retrans ÷ bytes_sent` high (loss/fabric). Check cloud single-flow caps (AWS: 5 Gb/s default, 10 Gb/s placement group, 25 Gb/s ENA Express).

```text
  # Module 2 Live Debugging & Tuning Deck
  ss -tin state established '( dport = :443 )'
  nstat -n && sleep 10 && nstat | grep -E 'Retrans|Listen'
  sysctl -w net.core.default_qdisc=fq
  sysctl -w net.ipv4.tcp_slow_start_after_idle=0
```

## 2.4 UDP, Multicast & Socket Multiplexing Bridge

**User Datagram Protocol (UDP)** (RFC 768) is a stateless **8-byte header** (src port, dst port, length, 16-bit checksum—optional on IPv4, mandatory on IPv6 except tunnels). It offers zero HOL blocking and direct IP datagrams, shifting five duties onto your app: reliability, ordering, congestion control (RFC 8085), flow control, and PMTU.

| Workload | Why UDP Wins | Production Pattern / Guardrail |
|---|---|---|
| **QUIC / HTTP/3** | Evolves past ossified middleboxes; per-stream order | 1200 B floor, ≤3× anti-amplification, GSO/GRO + eBPF CID |
| **DNS** | 1-packet RTT vs TCP handshake | EDNS0 **1232 B** (1280 − 40 − 8) + `TC=1` TCP fallback |
| **VoIP / Gaming** | Stale frames useless; conceal instead of stall | Jitter buffer, Forward Error Correction, NAT ping ≤25 s |
| **Market Data** | O(1) sender fan-out, symmetric switch delivery | Source-Specific Multicast (`232/8`), A/B + TCP replay |

- **UDP production traps**:
  - **Never fragment**: Set `IP_PMTUDISC_DO` and cap payloads at **1200 B** (avoids ECMP/firewall drops and 16-bit IPv4 ID wrap corruption).
  - **Silent RX drops**: Drops happen in the kernel socket queue during reader stalls (e.g. JVM GC pauses)—size `SO_RCVBUF ≈ peak_rate × p99.9_stall` and alert on `nstat` `UdpRcvbufErrors` and per-socket `d` in `ss -uanm`.
  - **Connected UDP clients**: Call `connect()` on single-peer UDP clients to cache routes (~16% faster send) and deliver ICMP errors via `MSG_ERRQUEUE` (NAT idle UDP entries still expire in 30–120 s).
  - **High-PPS & Multicast**: QUIC at 10 Gb/s (≈1.04 Mpps) needs `UDP_SEGMENT` (GSO, ~7.6× send speedup) and `recvmmsg` + `UDP_GRO` (~33× recv speedup). Cloud VPCs lack native multicast—use overlays (Aeron) or brokers.
- **Socket I/O & Multiplexing**: Stream `read()`/`write()` transfer *prefixes*, not messages; `EAGAIN` is TCP backpressure (never convert it into an unbounded heap queue—bound queues and pause upstream reads). `select` (1024-fd cap) and `poll` scan O(n) descriptors per call; `epoll` (Reactor, O(r) ready list) and `io_uring` (Proactor, batched completions + provided buffer rings) scale to millions of sockets, while `SO_REUSEPORT` shards accept queues across cores. On the JVM, virtual threads hide an `epoll` poller beneath blocking ergonomics (great below ~100k ops/s/core; Netty native `epoll`/`io_uring` wins above that). For deep Linux kernel NAPI, RSS/RPS/RFS steering, `epoll` internals, zero-copy, and C10M tuning, see [OS Fundamentals Ch 11–13](../os-fundamentals/03-storage-and-networking/11-network-rx-tx-path-napi-and-steering.md) and [Sockets, Epoll & C10M](../os-fundamentals/03-storage-and-networking/12-sockets-epoll-tcp-tuning-and-c10m.md).

---

# Module 3: Naming, TLS 1.3, Post-Quantum Crypto & QUIC

## 3.1 DNS End-to-End: Caches, Records & Production Traps

Domain Name System (DNS) is not a single lookup — it is a four-layer cache hierarchy with no invalidation protocol. Time-to-Live (TTL) is the only expiry mechanism, and application layers frequently ignore it.

```text
  [1. App Cache]  JVM InetAddress (30s fixed; IGNORES
       |          record TTL; Reactor Netty honors TTL)
       v getaddrinfo(3)
  [2. Host Stub]  libc / systemd-resolved (/etc/resolv)
       |          applies search list + ndots; RD=1
       v UDP/53 (or TCP/53 if TC=1 / >1232 B)
  [3. Recursive]  CoreDNS / Unbound / 1.1.1.1 (clamps
       |          min/max TTL; ONLY box that iterates!)
       v iterative queries (RD=0) on cache miss
  +-----------+    +------------+    +---------------+
  | Root  (.) |--->| TLD (com.) |--->| Auth (acme.)  |
  | 13 IDs,   |ref | referral + |ref | ANSWER (AA=1) |
  | 2000+ PoP |    | glue A/AAAA|    | TTL=60s       |
  +-----------+    +------------+    +---------------+
   Root + TLD NS sets cached 2-6 days; cold walk ~99ms,
   warm leaf hit ~0.4ms; QNAME minimization leaks 1 lbl
```

- **Glue records & EDNS(0):** When `acme.com`'s Name Server (NS) is in-bailiwick (`ns1.acme.com`), the parent Top-Level Domain (TLD) returns `ns1`'s IP in `ADDITIONAL` to break the circular loop.
- **1,232 B UDP ceiling:** Extended DNS (`OPT` pseudo-record) caps UDP at `1,232 B` (`1,280` IPv6 min Maximum Transmission Unit [MTU] − `40` IPv6 − `8` UDP) to prevent IP fragmentation. Larger replies set `TC=1` and retry over **TCP/53** — blocking TCP/53 in firewalls breaks DNSSEC and large `HTTPS`/`TXT` answers.

| Record | Holds | Operational Gotcha |
|---|---|---|
| `A` / `AAAA` | IPv4 / IPv6 RRset | Missing `AAAA` = `NODATA`, not error |
| `CNAME` | Single alias target | Illegal at zone apex (collides w/ SOA) |
| `SRV` / `TXT` | Host+port / SPF,DKIM | `TXT` splits at 255 B; HTTP skips SRV |
| `HTTPS`/`SVCB` | ALPN, hints, ECH key | RFC 9460: `alpn="h3,h2"` + apex alias |

- **TTL & failover arithmetic:** Authoritative query load scales with distinct caching resolvers `R`, not end users: `qps ≈ R ÷ TTL`. Lowering a TTL from `86,400 s` to `60 s` requires one full `old_TTL` (24 h) of lead time before all caches observe `60 s`.
- **Why DNS fails at fast failover:** Total failover time is `T_detect + T_publish + T_ttl + T_client + T_pool`. Warm Spring Boot and gRPC connection pools never re-resolve until evicted, so bound outbound pools with jittered `maxLifeTime` (5–10 min).
- **Negative caching (`NXDOMAIN` vs. `NODATA`):** Cached for `min(SOA.MINIMUM, SOA.TTL)` (RFC 2308), where Start of Authority (SOA) sets zone defaults. Publishing an empty Resource Record set (RRset) poisons resolvers globally for the full negative TTL.
- **Kubernetes `ndots:5` DNS storm:**

```text
  Pod resolves: payments.prod.svc.cluster.local (4 dots)
    4 dots < ndots:5 -> walks 4 search domains first!
    1. payments...local.prod.svc.cluster.local  NXDOMAIN
    2. payments...local.svc.cluster.local       NXDOMAIN
    3. payments...local.cluster.local           NXDOMAIN
    4. payments...local.ec2.internal            NXDOMAIN
    5. payments.prod.svc.cluster.local.         ANSWER
  x 2 (parallel A + AAAA) = 10 UDP queries per lookup!
```

  Parallel `A`/`AAAA` UDP queries from one source port also race Linux `conntrack`, dropping one packet and causing 5 s p99 stalls (`timeout:5`). Fix: append a trailing dot (`.`), set `ndots:2` + `timeout:1` in `dnsConfig`, and run NodeLocal DNSCache.
- **DNSSEC chain of trust:** DNS Security Extensions (DNSSEC) verify `DS` (in parent) → `DNSKEY` (Key/Zone Signing Keys, KSK/ZSK) → `RRSIG`, using `NSEC`/`NSEC3` for authenticated denial. It guarantees integrity (never confidentiality) and fails closed on expired signatures; inspect `SERVFAIL` via RFC 8914 Extended DNS Errors (EDE).
- **Anycast & Encrypted DNS:** **Anycast DNS** (e.g., Cloudflare `1.1.1.1`) advertises one prefix via Border Gateway Protocol (BGP) from hundreds of Points of Presence (PoPs) to absorb DDoS and serve locally.

| Protocol | Transport | Visibility & Key Benefit |
|---|---|---|
| DoT | TLS TCP/853 | Firewall-auditable; dedicated port |
| DoH | HTTPS/443 | Blends w/ web; bypasses UDP blocks |
| DoQ | QUIC/853 | 0-RTT + zero HOL blocking |
| ODoH | Proxy+HTTPS | Splits client IP from query name |

```bash
# Trace delegation, inspect HTTPS RR, check Anycast PoP
dig +trace +nodnssec api.example.com A
dig +short HTTPS cloudflare.com && dig +nsid @1.1.1.1
```

## 3.2 TLS 1.3 & Post-Quantum Crypto (`X25519MLKEM768`)

Transport Layer Security (TLS) 1.3 (RFC 8446) cuts full handshakes from 2 Round-Trip Times (RTT) in TLS 1.2 to **1 RTT** by pruning 338 suites to 5 Authenticated Encryption with Associated Data (AEAD) ciphers (`AES-128/256-GCM`, `ChaCha20-Poly1305`) so clients speculatively send an ephemeral Elliptic Curve Diffie-Hellman (ECDHE) `key_share` in flight 1.

```text
  Client                                         Server
    |-- ClientHello (key_share: X25519MLKEM768, --->| t=0
    |   X25519, SNI/ECH, ALPN: h2, ver: 0x0304)     |
    |<- ServerHello (chosen key_share, suite) ------| 0.5
    |   ==== Handshake AEAD keys active (HKDF) ==== | RTT
    |<- EncryptedExtensions (selected ALPN: h2) ----|
    |<- Certificate (chain + SCTs, ENCRYPTED!) -----|
    |<- CertificateVerify (ECDSA sig over hash) ----|
    |<- Finished (HMAC) [+ optional 0.5-RTT data] --|
    |-- Finished + GET /api HTTP/2 ---------------->| 1.0
    |<- 200 OK -------------------------------------| 1.5
  Wrong key_share guess -> HelloRetryRequest (+1 RTT)
```

- **Forward secrecy & crypto CPU:** Ephemeral ECDHE is mandatory; static RSA key transport, CBC padding oracles, RC4, TLS compression, and renegotiation are deleted. Keys derive via an HMAC-based Key Derivation Function (HKDF) ladder; record nonces are `write_iv XOR seq_num` (zero wire overhead), and AES-GCM rekeys via `KeyUpdate` before `2^24.5` records (≈390 GiB). **ECDSA P-256** certs deliver ≈22,000 sigs/s/core vs. ≈350 for RSA-2048 (63× gain).
- **Session Tickets & 0-RTT Replay Risk:** Post-handshake `NewSessionTicket` derives a Pre-Shared Key (PSK) cutting server handshake bytes by ~92% (use `psk_dhe_ke` to preserve forward secrecy). Sync and hourly-rotate stateless Session Ticket Encryption Keys (STEKs) across load-balancer nodes or resumption silently fails. **0-RTT early data** gives confidentiality with **zero freshness**:

```text
  Attacker captures & duplicates ClientHello + 0-RTT:
    +-> Edge PoP A accepts 0-RTT -> EXECUTES POST /charge
    |   (attacker drops PoP A's ServerHello to client)
    +-> Edge PoP B rejects 0-RTT -> full TLS handshake
        -> client retries request -> EXECUTES #2!
```

  **Never allow non-idempotent `POST`/`PUT`/`DELETE`, credentialed mutations, or gRPC calls on 0-RTT.** Terminate 0-RTT at the edge, tag requests with `Early-Data: 1`, and return `425 Too Early` (RFC 8470) on unsafe routes.
- **mTLS & ECH:** Mutual TLS (mTLS) adds server `CertificateRequest` + client `CertificateVerify`; service meshes (Envoy/SPIFFE) rotate 1–24 h private certs (HTTP/2 forbids post-handshake auth per RFC 8740). **Encrypted Client Hello (ECH)** (RFC 9849) seals an inner `ClientHello` with a Hybrid Public Key Encryption (HPKE) key from DNS `HTTPS` records, hiding Server Name Indication (SNI) behind a shared `public_name` (requires DoH/DoT so DNS does not leak SNI).
- **CT & Revocation:** Browsers hard-fail missing Certificate Transparency (CT) Signed Certificate Timestamps (SCTs). Online Certificate Status Protocol (OCSP) checks failed via privacy leaks and soft-fail timeouts, replaced by OCSP stapling, pushed Bloom-filter cascades (CRLite), and short cert lifetimes (200 d → 100 d → 47 d).
- **Post-Quantum TLS (`X25519MLKEM768`):** Shor's algorithm breaks classical key exchange *retroactively* (**Harvest Now, Decrypt Later** — Mosca's inequality `X + Y > Z`, where `X` = data shelf-life, `Y` = migration years, `Z` = years to quantum threat), while signatures only break *prospectively*. Hybrid `X25519MLKEM768` (RFC 10024: classical `X25519` + NIST FIPS 203 **ML-KEM-768** lattice Key Encapsulation Mechanism) concatenates both secrets (`64 B`) into HKDF — safe if *either* holds, and deployed by default across browsers, CDNs, and edge proxies.

```text
  Classical ClientHello (~500 B) -> 1 TCP segment
  X25519MLKEM768 ClientHello (~1,720 B, key_share=1216 B)
    [ Seg 1: 1,460 B ---------------- ][ Seg 2: 260 B ]
  Legacy DPI firewalls assuming 1-pkt CH -> black hole!
```

- **Packet-size reality:** ML-KEM-768 is faster in CPU than X25519 (~25 µs), but pushing `ClientHello` past 1 KiB broke legacy Deep Packet Inspection (DPI) firewalls and SNI load balancers until upgraded. Full PQ certificate chains (`ML-DSA-44`, ~15 KiB) overflow TCP's Initial Congestion Window (`IW10 ≈ 14.6 KiB`) and add +1 RTT, motivating Merkle Tree Certificates (~800 B proofs).

```bash
# Verify hybrid PQ group, cert chain, and hostname check
openssl s_client -connect api.example.com:443 -tls1_3 \
  -groups X25519MLKEM768:X25519 -verify_hostname \
  api.example.com -showcerts </dev/null
```

## 3.3 QUIC Internals (RFC 9000 / 9001 / 9002)

QUIC rebuilds reliable, congestion-controlled transport + TLS 1.3 over UDP to defeat two TCP walls: (1) **middlebox ossification** of plaintext TCP headers (which stalled TCP Fast Open), and (2) TCP's single ordered byte stream causing transport **Head-of-Line (HOL) blocking**. QUIC authenticates headers, encrypts frames and packet numbers (header protection), and greases bits + ships QUIC v2 so middleboxes cannot ossify around it.

```text
  Client (RTT=60ms)                               Server
    |-- UDP >=1200 B: Initial[CRYPTO(CH)+PAD] ----->| t=0
    |   (1200 B floor gives server 3x = 3600 B cap) |
    |<- Coalesced UDP: Initial[ACK,SH] + -----------| 30ms
    |   Handshake[EE,Cert,CV,Fin] + 1-RTT[SETTINGS] |
    |-- Initial[ACK] + Handshake[Fin] + ----------->| 60ms
    |   1-RTT[STREAM(0): GET /feed]                 |
    |<- 1-RTT[HANDSHAKE_DONE + 200 OK] -------------| 90ms
  1-RTT cold vs 2-RTT TCP+TLS; 0-RTT sends GET at t=0
```

- **Independent streams & two-level flow control:** Streams sit *below* reliability, so a dropped UDP datagram stalls only the 1–2 streams inside it. Receivers enforce both per-stream (`MAX_STREAM_DATA`) and connection (`MAX_DATA`) budgets so one fast stream cannot starve peers; stalled senders emit `*_BLOCKED` diagnostic frames.
- **Connection IDs (CIDs) & seamless migration:** Identity moves from the IP/port 4-tuple to a receiver-chosen CID. Switching Wi-Fi → 5G picks an unused CID (preventing cross-network tracking), validates via `PATH_CHALLENGE`/`PATH_RESPONSE`, and keeps TLS keys and open streams alive while resetting `cwnd`/RTT for the new path.
- **The L4 Load-Balancer trap:** Standard 4-tuple L4 load balancers hash a migrated client's new IP to a different backend lacking session keys, triggering a **Stateless Reset** that kills the connection. Fix: terminate QUIC at the edge, or deploy CID-aware routing (QUIC-LB / eBPF `SO_REUSEPORT` steering).
- **Loss detection without ambiguity (RFC 9002):** QUIC **never retransmits a packet**; lost *frames* are repacked into new packets with strictly monotonic 62-bit packet numbers. Every ACK gives a clean RTT sample (minus reported `ACK Delay`), eliminating Karn's algorithm. Loss fires after 3 higher ACKed packets or `1.125 × RTT`; Probe Timeout (`PTO = srtt + max(4×rttvar, 1ms) + max_ack_delay`) removes Linux TCP's 200 ms Retransmission Timeout (RTO) floor.
- **Userspace vs. kernel reality:** Per-packet syscalls and AEAD cost ~10–20% more CPU than kTLS/TSO TCP unless **UDP GSO/GRO** (Generic Segmentation/Receive Offload) batching is enabled (3–4× throughput jump). Edge HTTP/3 remains userspace (`quiche`, `ngtcp2`, `quinn`), while official in-kernel Linux QUIC (`IPPROTO_QUIC`) is targeting Linux 7.5.

# Module 4: Application & Wire Protocols — HTTP, gRPC, Realtime & Messaging

## 4.1 HTTP Evolution: HTTP/1.1 → HTTP/2 → HTTP/3

RFC 9110 keeps HTTP semantics identical across versions; only framing, multiplexing, and header codecs evolved.

- **HTTP/1.1 (RFC 9112):** Persistent keep-alive + chunked framing (where proxy/origin disagreement on `Content-Length` vs. `Transfer-Encoding` caused request smuggling). Strict alternation forced browsers into **6 TCP connections per origin** (6× handshakes, 6× slow start, repeated headers); pipelining died because responses had to arrive in request order.
- **HTTP/2 (RFC 9113):** Binary 9-byte frames multiplex streams over one TCP socket (negotiated via TLS Application-Layer Protocol Negotiation [ALPN] `h2`). **HPACK** (RFC 7541: 61-entry static + 4 KiB FIFO dynamic table + Huffman) cuts 80 subresource headers from ~57 KiB to ~3 KiB (~19×). `GOAWAY` drains cleanly; enforce `MAX_CONCURRENT_STREAMS` and overhead budgets against `CONTINUATION` floods, Rapid Reset, and MadeYouReset DoS.

```text
  HTTP/2 over TCP (1 lost packet freezes ALL K streams):
    [D(1)][D(3)][LOST:5][D(7)][D(1)][D(5)] -> ALL WAIT!
    stall = L x RTT x K  (vs L x RTT x 1.5 on QUIC: ~20x)

  HTTP/3 over QUIC (streams ordered independently):
    Stream 1, 3, 7 -> delivered immediately!
    Stream 5       -> waits alone for lost frame
```

- **HTTP/2 flow-control trap:** Default `65,535 B` windows cap a 100 ms RTT link at `65,535 ÷ 0.1 ≈ 5.2 Mb/s` regardless of TCP tuning — tune initial stream + connection windows or auto-tune via `PING` BDP probes.
- **HTTP/3 (RFC 9114):** Thin framing over QUIC streams (no `CONTINUATION`, `WINDOW_UPDATE`, or `RST_STREAM`). **QPACK** (RFC 9204) decouples header compression from packet order via encoder/decoder uni-streams and a per-block `Required Insert Count`. Advertise via DNS `HTTPS` RR `alpn="h3,h2"` to skip `Alt-Svc`'s cold HTTP/2 round trip.

| Feature | HTTP/1.1 | HTTP/2 | HTTP/3 |
|---|---|---|---|
| Transport | TCP (6 conns) | TCP (1 conn) | QUIC / UDP |
| Framing | Text / chunked | 9 B binary | QUIC streams |
| Headers | Plaintext | HPACK (ordered) | QPACK (async) |
| HOL Block | App + TCP | TCP (all strms) | Per-stream only |

## 4.2 gRPC / Protobuf vs. REST

gRPC combines **Protobuf** binary encoding, **HTTP/2 stream mapping**, and a **client-side resilience policy engine**. JSON/REST payloads incur 3–5× wire bloat, heavy JVM GC allocations, and unenforceable schema drift.

```text
  Protobuf Wire Record: [tag varint][value]
    tag = (field_number << 3) | wire_type
    wire_type: 0=VARINT, 1=I64, 2=LEN(len+bytes), 5=I32
    varint: base-128 LE, MSB=1 -> more bytes follow
    zigzag(n) = (n << 1) ^ (n >> 31)  [-1 -> 0x01, 1 B]

  gRPC over HTTP/2 Stream (POST /pkg.Service/Method):
    HEADERS -> :method POST, te: trailers, grpc-timeout
    DATA    -> [1B compress][4B BE len][protobuf bytes]
    HEADERS <- :status 200 (even on RPC failure!)
    DATA    <- [1B flag][4B BE len][protobuf response]
    TRAILER <- grpc-status: 0, grpc-message (MANDATORY)
```

- **Why field numbers are forever:** Field names never touch the wire; numbers `1..15` fit in 1-byte tags (put hot fields here), and deleted numbers must be locked with `reserved 4, 7 to 9;`. Use `sint32`/`sint64` for signed ints (plain `int32 -1` sign-extends to **10 bytes**). Unknown tags skip cleanly via `wire_type` (`LEN` enables forward-compatible proxies). Output is **not canonical** (map order varies) — never sign raw serialized bytes.
- **RPC modes & backpressure:** Unary, server-, client-, and bidi-streaming share identical framing (only `END_STREAM` differs). HTTP/2 byte windows do not halt a tight server `onNext()` loop — check `isReady()` / `request(n)` or heap-OOM.
- **Deadline propagation:** `grpc-timeout: 250m` sends *relative remaining duration* (immune to host clock skew). Every hop computes `outbound = min(inbound − spent − slack, local_cap)`. Default deadline is **infinite** — always set one and propagate `io.grpc.Context` across thread pools.

```text
  Gateway (budget 1000ms) --grpc-timeout: 1000m--> Orders
  Orders  (spent 45ms)    --grpc-timeout:  955m--> Pricing
  Pricing (spent 305ms)   --grpc-timeout:  650m--> DB Svc
  t=1000ms -> DEADLINE_EXCEEDED up + RST_STREAM(CANCEL)
              down -> stops zombie DB queries immediately!
```
- **Retries:** Retry at **one layer only** (3 attempts × 4 hops = `3^4 = 81×` storm), strictly on `UNAVAILABLE` with token-bucket `retryThrottling` — **never retry `DEADLINE_EXCEEDED`**.
- **Why L4 load balancers break gRPC:**

```text
  [Client] --1 long HTTP/2 conn--> [L4 LB] -> [Pod 1:100%]
                                           -> [Pod 2:  0%]
                                           -> [Pod 3:  0%]
  L4 balances TCP connections; HTTP/2 multiplexes ALL RPCs
  onto 1 socket -> autoscaled pods sit completely idle!
```

  Fix: use an **L7 load balancer** (Envoy, ALB, Istio) or **client-side LB** (`round_robin`, subsetting, or proxyless `xds:///`), plus server `maxConnectionAge` (e.g., 30 m ±10% jitter) triggering two-phase `GOAWAY` rebalancing. Keep client `keepAliveTime ≥` server `permitKeepAliveTime` to avoid `ENHANCE_YOUR_CALM` (`too_many_pings`) drops.

## 4.3 Realtime Edge Protocols & 1M-Connection Fanout

| Protocol | Wire & Direction | Key Trade-Off |
|---|---|---|
| Long Poll | Repeated HTTP GET | ~1 KiB hdr/event; cursor gap |
| SSE | `text/event-stream` 1-way | Free `Last-Event-ID`; LLM std |
| WebSocket | HTTP `101` Upgrade 2-way | 2-14 B frames; TCP HOL block |
| WebTrans. | H3 `CONNECT` streams+dgram | Zero HOL + lossy dgram; H3 req |

- **Server-Sent Events (SSE):** Unending HTTP response (`id:`, `data:`, blank-line dispatch, `:` keepalive comments). HTTP/2 eliminates the old 6-conn/origin tab limit; `EventSource` gives free auto-reconnect with `Last-Event-ID` resume cursors, while `fetch` + `ReadableStream` SSE is the dominant wire format for **LLM token streaming** (supports `Authorization` headers).
- **WebSocket (RFC 6455):** `Upgrade: websocket` → `101` (`Sec-WebSocket-Accept = base64(SHA-1(key || GUID))` anti-confusion guard). Validate `Origin` + short-lived auth tickets to defeat Cross-Site WebSocket Hijacking (CSWSH). Client→server frames carry a 4 B XOR mask (prevents proxy cache poisoning); server→client is unmasked (zero-copy friendly). **Disable or cap `permessage-deflate`**: default zlib contexts consume **~300 KiB/connection** (300 GiB at 1M sockets).
- **WebTransport over HTTP/3:** Modern successor to WebSockets using extended `CONNECT` (`:protocol=webtransport-h3`) to multiplex independent reliable streams + unreliable ~1,200–1,418 B datagrams (zero HOL blocking for games, audio, cursors) plus `WT_DRAIN_SESSION` for zero-drop rolling deploys.

```text
  1M-Connection Fanout (~6-20 KiB/idle conn)
  [Clients] --TLS/WS/SSE--> [Edge GW Pods (epoll/Netty)]
                                 |  interest-routed sub
                                 v  (never broadcast-all)
                            [Backplane: Redis/NATS/Kafka]
  1) Low tcp_rmem min + SSL_MODE_RELEASE_BUFFERS
  2) Slow socket: conflate by key (prices) or close at
     watermark — NEVER block shared room fanout
  3) Full-jitter reconnect (J >= C / accept_rate) stops
     metastable thundering herds after a node crash
```

## 4.4 Messaging Protocols on the Wire

Broker throughput is decided by **how many messages share one framing decision** (one syscall, one CRC, one `sendfile`).

| Broker | Framing | Routing / Ack | Sweet Spot |
|---|---|---|---|
| Kafka | 4 B len + batch | Partition offset | High-tput log |
| Redis/Valkey | RESP3 type+CRLF | Pipelined / PEL | Cache + Streams |
| AMQP 0-9/1.0 | 8 B hdr / credit | Exchange / link | Complex queues |
| MQTT 5.0 | **2 B** + varint | Topic + QoS 0-2 | IoT / bad links |

- **Kafka:** Length-prefixed binary RPCs (`ApiVersions` handles compatibility). **RecordBatch v2** packs a 61 B plaintext header (`baseOffset`, `CRC-32C`, `producerId`, `epoch`, `baseSequence`) plus delta-encoded zigzag varint records compressed as one `zstd` block. Batching 200 records (`linger.ms=5`, default since Kafka 4.0) with `zstd` turns a +46% singleton overhead into a −73% wire reduction. Kafka 4.x runs KRaft-only with KIP-848 incremental broker-side rebalances and KIP-932 share groups for per-record queue locks.

```text
  Kafka Zero-Copy Fetch (Plaintext vs. JVM TLS)
  Plaintext: Page Cache ==DMA(sendfile)==> NIC (0 copies!)
  JVM TLS:   Page Cache -> Heap -> AES -> Socket -> NIC
             (+20-40% CPU until kTLS offload lands in JVM)
```

- **Redis / Valkey RESP3:** Commands are length-prefixed bulk string arrays (`*3\r\n...`), zero-escape and trivial to parse. Single-socket throughput is RTT-bound (`1 ÷ RTT` = 4k ops/s at 0.25 ms); **pipelining** depth `P` scales to `P ÷ RTT` (5–10×; Lettuce auto-pipelines, Jedis pools do not). **RESP3** (`HELLO 3`) adds `%` maps and `>` out-of-band server pushes — enabling Pub/Sub and `CLIENT TRACKING` cache invalidations on the command connection. Use **Streams** (`XREADGROUP` + `XACK` + Pending Entries List [PEL]) for durable queues, never fire-and-forget Pub/Sub.
- **AMQP (0-9-1 vs. 1.0):** AMQP 0-9-1 multiplexes channels over TCP; each publish sends **3 frames** (`METHOD` + `HEADER` + `BODY`, ending in `0xCE`) enabling broker-side exchange routing and per-message TTL/priority without reading bodies — always set `basic.qos(prefetch)` (default `0` = unlimited → consumer OOM). AMQP 1.0 (native in RabbitMQ 4.x) uses containers/links, pull-based **link credit** end-to-end backpressure, and explicit settlement modes.
- **MQTT (3.1.1 / 5.0):** **2-byte fixed header** (type/flags + base-128 varint remaining length) — a 16 B sensor publish vs. 300+ B HTTPS.

```text
  MQTT Quality of Service (QoS) Ladder
    QoS 0 (at-most-once):  PUBLISH ->              (1 pkt)
    QoS 1 (at-least-once): PUBLISH -> <- PUBACK    (1 RTT)
    QoS 2 (hop-local EOS): PUBLISH -> <- PUBREC
                           PUBREL  -> <- PUBCOMP   (2 RTT)
  Default to QoS 1 + idempotent consumer; set MQTT 5
  Topic Aliases & Session Expiry to prevent broker OOM.
```

```bash
# Live protocol probes: HTTP/3, HTTP/2 frames, gRPC
curl -sI --http3 https://example.com | head -3
nghttp -nv https://example.com/ | head -30
grpcurl -max-time 2 -d '{"id":42}' api:443 pkg.Svc/Get
```

---

# Module 5: Internet Scale — BGP, Anycast CDNs & L4/L7 Load Balancing

## 5.1 Routing & BGP: Policy Engine of the Internet

Interior Gateway Protocols (IGPs) like Open Shortest Path First (OSPF) and IS-IS flood full link-state topologies inside one trusted network. They fail across the ~79,000 independent networks on the internet because of scale (>1M IPv4 prefixes), mutual distrust, and commercial policy.

The **Border Gateway Protocol (BGP-4, TCP/179)** is a path-vector policy engine connecting **Autonomous Systems (ASNs)**. Routing follows invoices via the **Gao–Rexford valley-free model**: prefer **Customer** routes (they pay you) over **Peer** routes (free at Internet Exchange Points, IXPs, via route servers) over **Provider** routes (you pay). Export peer/provider routes *only* to customers—violating this creates a **route leak** where you carry traffic nobody pays you to transit.

- **eBGP vs. iBGP:** External BGP (eBGP) links different ASNs, prepending its own ASN to `AS_PATH` (giving exact loop prevention: drop if own ASN appears) and rewriting `NEXT_HOP`. Internal BGP (iBGP) distributes routes inside an AS *without* altering `AS_PATH` or `NEXT_HOP`—always set `next-hop-self`, or core routers mark prefixes inaccessible when the external link subnet is absent from the IGP. Because iBGP forbids re-advertising iBGP-to-iBGP (split horizon), networks replace `O(n²)` full meshes with **Route Reflectors (RRs)** plus **ADD-PATH (RFC 7911)** to prevent path hiding and enable sub-second backup failover.

```text
BGP BEST-PATH SELECTION (first tie-break wins)
==============================================
0. Drop if NEXT_HOP is unreachable in IGP
1. Highest LOCAL_PREF   (intra-AS: Cust 200>Peer 150>100)
2. Locally originated   (prefer own injected prefix)
3. Shortest AS_PATH     (hop count — NOT latency!)
4. Lowest ORIGIN        (IGP < EGP < INCOMPLETE)
5. Lowest MED           (same neighbor AS; advisory)
6. eBGP over iBGP       (prefer external exit)
7. Lowest IGP metric    ("Hot-Potato": dump to nearest
                         exit to minimize backbone cost)
8. Deterministic tie    (oldest eBGP / lowest Router-ID)
```

`LOCAL_PREF` gives strong *outbound* control; *inbound* traffic is steered weakly via `AS_PATH` prepending, Multi-Exit Discriminator (MED), or BGP communities (`NO_EXPORT`, `BLACKHOLE` RFC 7999 for DDoS drops).

### BGP Hijacks, Route Leaks & RPKI Defense

Because BGP trusts announcements and router Forwarding Information Bases (FIBs) apply **Longest Prefix Match (LPM)** before BGP policy, an unauthorized `/25` always steals traffic from a legitimate `/24`:

| Failure Class | Mechanism & Real Incident | Defense |
|---|---|---|
| **Hijack** | Wrong origin ASN or `/25` steal (Pakistan Telecom/YouTube 2008; crypto DV-TLS thefts) | **RPKI ROV** drops invalid origin |
| **Route Leak** | Right origin, valley-free breach (Allegheny→Verizon 2019 degraded Cloudflare/AWS) | **RFC 9234 OTC**, **ASPA**, max-prefix, IRR filters |
| **Self-Withdraw** | Faulty automation pulls own routes (Meta 2021 6h outage; Cloudflare 1.1.1.1 2025) | Min-floor guards, RFC 8326 `GRACEFUL_SHUTDOWN` |

- **Resource Public Key Infrastructure (RPKI):** Regional registries sign **Route Origin Authorizations (ROAs)** binding `(prefix, maxLength, origin ASN)`. Always set `maxLength` equal to the exact announced prefix (RFC 9319)—loose `maxLength` enables forged sub-prefix hijacks.

```text
RPKI ROUTE ORIGIN VALIDATION (ROV) PIPELINE
===========================================
  RIR CA ──► Signed ROA (prefix, maxLen, origin ASN)
                 │ RRDP / rsync (~10 min refresh)
                 ▼
  Relying Party (Routinator / rpki-client)
                 │ RTR protocol (TCP/323)
                 ▼
  Router eBGP Ingress: VALID | INVALID→DROP | NOTFOUND
```

- **Why RPKI Alone Cannot Stop Leaks:** In a leak, the origin ASN is valid, so ROV passes it. **RFC 9234** adds BGP Roles (`provider`/`peer`/`customer`) plus the **Only-To-Customer (OTC)** tag to detect leaks automatically, while **Autonomous System Provider Authorization (ASPA)** signs upstream provider lists to validate paths (succeeding where cryptographic **BGPsec** stalled due to requiring an unbroken hop-by-hop chain).

---

## 5.2 Anycast & Global CDN Edge Delivery

Light in silica fiber travels at ≈204 km/ms; real cable detours yield `RTT_ms ≈ great_circle_km ÷ 100`. Because cold TCP+TLS 1.3 connections pay `RTT × (n_handshake + 1 + slow_start_doublings)`, moving TLS/QUIC termination from Virginia (200 ms RTT) to a local Point of Presence (PoP, 5 ms RTT) drops a 200 KB JS bundle from ~1,400 ms to ~35 ms—and accelerates even uncacheable dynamic APIs (~3× faster) via warm pooled origin connections.

**Anycast** advertises the *same* IP prefix from 300+ PoPs so BGP steers users to the topologically nearest edge, yielding fast failover (no DNS TTL wait) and automatic DDoS dilution across all PoPs. Two operational trade-offs:
1. **Policy-shaped catchments:** ~20% of users land on latency-suboptimal PoPs due to ISP peering politics; Content Delivery Networks (CDNs) fix the tail via DNS steering, EDNS Client Subnet (ECS), or SDN egress overrides (Google Espresso, Meta Edge Fabric).
2. **Mid-flow route flaps:** A BGP shift sends an active TCP 4-tuple to a stateless PoP (`RST`). Production edges survive this via **QUIC Connection IDs (CIDs)** carrying routable server IDs and **L4 inter-PoP backbone forwarding** (Cloudflare Unimog) during graceful PoP drains (divert new flows over backbone → drain existing → withdraw BGP → warm cache slowly on re-entry).

```text
MULTI-TIER CDN CACHE HIERARCHY & COALESCING
===========================================
  1,000 concurrent misses for /hero.jpg
        │
        ▼
  [ Edge PoPs (300+) ] ──► 95% hit; coalescing collapses
        │ 5% miss          1,000 misses → 1 fetch/PoP
        ▼
  [ Regional / Upper ] ──► pools long-tail storage
        │ ~1.2% miss       (cuts miss ratio via k^(1-α))
        ▼
  [ Origin Shield ]    ──► 1 fan-in near origin; merges
        │ 0.6% miss        300 PoPs → 1 origin req/TTL
        ▼
  [ Customer Origin ]  ──► offload = 1 − (orig/served B)
```

- **Cache Key Cardinality & Poisoning:** Variant count multiplies as `V = Π card(d)`. Adding 4 languages × 3 device classes × 2 encodings cuts arrival rate `λ ÷ 24`, crashing a 99% hit ratio to 19% under LRU. Normalize keys, strip `utm_*`/`Cookie`/`User-Agent`, and never leave an origin-varying header (e.g., `X-Forwarded-Host`) unkeyed—one crafted request poisons the cached entry for all users.
- **Freshness & Stampede Defense:** Separate browser vs. edge lifetimes via `Cache-Control: max-age=60` and `CDN-Cache-Control: max-age=86400` (RFC 9213), paired with tag-based instant purge (`Cache-Tag` / `Surrogate-Key` over replicated logs, ~150 ms globally—trigger from `@TransactionalEventListener(AFTER_COMMIT)` in Spring). Combine `stale-while-revalidate` (serve stale instantly while refreshing async), `stale-if-error`, and ±10% TTL jitter to defeat synchronized expiry herds.
- **JVM Origin & Client Pitfalls:** Set origin idle keep-alive *higher* than CDN idle timeout (prevents 502 races on half-closed sockets), and cap JVM HTTP pool `maxLifeTime` + `networkaddress.cache.ttl` so services follow DNS/GSLB failovers.

---

## 5.3 L4 vs L7 Load Balancing & Graceful Draining

"L4 vs. L7" is a packet-inspection budget: **L4** hashes the 5-tuple at ~10 Mpps/box (~100 B/flow), **L4.5** peeks TLS Server Name Indication (SNI) without keys, and **L7** terminates TCP/TLS to route per request (~10–50 KB/conn). Production architectures stack both:

```text
PRODUCTION INGRESS LOAD-BALANCING PIPELINE
==========================================
  Client ──► Anycast BGP (picks nearest site)
                 │
                 ▼
            Router ECMP (5-tuple hash across L4 fleet)
                 │
                 ▼
            L4 LB: Maglev / Katran / Unimog / AWS NLB
            (consistent hash + local LRU flow table)
                 │  encap (DSR) or DNAT
                 ▼
            L7 Proxy: Envoy / Nginx / HAProxy / ALB
            (TLS term, HTTP/2-gRPC mux, P2C/EWMA)
                 │  pooled backend conns
                 ▼
            App Backends (Spring Boot / Go / LLM GPUs)
```

### L4 Mechanics: DSR & Maglev Consistent Hashing

```text
DIRECT SERVER RETURN (DSR — OFFLOADS ~95% OF BYTES)
===================================================
  Client ──► [ L4 LB ] ──IPIP/GUE encap──► [ Backend ]
     ▲                                     (VIP on lo:0)
     └────────── direct reply (src=VIP) ────────┘
  MTU math: 1500 − 20 B (IPIP) = 1480 → clamp MSS 1440
```

- **Direct Server Return (DSR):** Because HTTP replies are 10–100× larger than requests, DSR encapsulates inbound packets (L2 MAC rewrite, IPIP, GRE, or Generic UDP Encapsulation, GUE) so backends reply straight to clients using the Virtual IP (VIP) on a non-ARPing `lo:0` interface—saving ~95% of LB egress and preserving client IP. Always clamp TCP MSS (`1440` for IPIP) or Path MTU Discovery blackholes stall large responses.
- **Maglev Consistent Hashing:** Plain modulo-N ECMP disrupts `N÷(N+1)` flows on fleet churn; RFC 2992 hash-threshold disrupts 50%. **Maglev** fills a deterministic 65,537-slot table from each backend's `(offset, skip)` permutation so any L4 node independently picks the *same* backend without shared state. Paired with a local LRU flow table, single-tier changes preserve connections (never drain L4 nodes and roll backends together—that two-failure hole causes `RST`).

### L7 Algorithms, gRPC Pinning & Graceful Draining

| Algorithm | Key Mechanism | Best Use & Trap |
|---|---|---|
| **Round-Robin** | Cyclic counter | Uniform hosts; breaks under GC/slow pods |
| **Least-Conn** | Min in-flight | Triggers **herd effect** on new pods across LBs |
| **P2C** | Min of 2 random picks | **Default win:** `P[q≥k] ≈ λ^(2^k−1)` (400× fewer deep queues at `k=6, λ=0.9`) |
| **Peak-EWMA** | `ewma(RTT) × (q+1)` | Tail-latency & auto-zone-aware (Linkerd/Finagle) |
| **Bounded CH** | Ring + cap `c=1.25–1.5` | Cache affinity without hot-key melt; powers LLM KV-cache routing (Gateway API Inference Ext.) |

- **HTTP/2 & gRPC Multiplexing:** L4 connection balancing pins hundreds of gRPC streams onto one pod while autoscaled replicas sit idle. Fix with L7 per-request proxying (Envoy), server `MAX_CONNECTION_AGE` (`GOAWAY` rotation), or client-side `round_robin` (overriding `grpc-java`'s `pick_first` default). Configure Envoy **slow start** for JVM JIT warm-up and **panic threshold** (default 50%) so relative outlier detection (`1.9σ` ejects ~2.9% of healthy hosts by noise) never cascades into total outage.
- **Graceful Draining Race:** Kubernetes `EndpointSlice` removal and pod `SIGTERM` execute concurrently with no happens-before edge:

```text
GRACEFUL DRAINING BUDGET (BEATING THE K8S RACE)
===============================================
  t=0  SIGTERM path: preStop sleep (10s) ──► SIGTERM ──►
       Endpoint path: EndpointSlice update ─► Envoy/LB
       (must finish BEFORE app stops accepting!)
  Rule: terminationGracePeriod ≥ preStop + maxReq + 5s
```

Proxies send `Connection: close` (HTTP/1.1) or `GOAWAY` (HTTP/2) while Spring Boot (`server.shutdown=graceful`, default since 3.4) finishes in-flight requests and drains `@Async`/Kafka pools.

---

# Module 6: Cloud VPCs, Service Meshes & Dataplane Architecture

## 6.1 Cloud VPC Networking: Fabrics, Policy & Cost Traps

A cloud **Virtual Private Cloud (VPC)** is a software-defined forwarding-and-policy database (AWS Nitro / GCP Andromeda), not a shared Ethernet LAN:

```text
CLOUD VPC PACKET PATH (ENCAPSULATION + MAPPING LOOKUP)
======================================================
  VM A (10.0.1.20) ──► Host Nitro/Andromeda SmartNIC
                           │ lookup (vpc-id, 10.0.2.30)
                           │ + check Security Group
                           ▼
                    Encap over Clos Physical Fabric
                           │
                           ▼
  VM B (10.0.2.30) ◄── Dest SmartNIC (decap + SG check)
```

Because there is no shared broadcast medium, promiscuous `tcpdump`, gratuitous ARP failover, and L2 broadcast do not exist.

### CIDR Planning, Subnets & Security Groups vs. NACLs

- **CIDR Planning:** Primary VPC CIDRs are immutable. AWS reserves **5 IPs per subnet** (`.0` net, `.1` router, `.2` VPC DNS, `.3` spare, `.255` broadcast), giving `2^(32−prefix) − 5` usable IPs (GCP reserves 4). Carve non-overlapping RFC 1918 blocks (`10.0.0.0/8`) via IPAM before peering or M&A; put high-churn EKS pods in secondary `100.64.0.0/10` space with **prefix delegation** (`/28` per ENI slot) to avoid IP exhaustion.
- **Public vs. Private Subnets:** A subnet is "public" strictly because its route table points `0.0.0.0/0` to an **Internet Gateway (IGW)** (vs. a **NAT Gateway**). Route tables use LPM—an over-specific `/24` route silently overrides the VPC `local` `/16` route and can blackhole a subnet.
- **Security Groups (SGs) vs. Network ACLs (NACLs):** SGs are **stateful**, allow-only unions on Elastic Network Interfaces (ENIs) supporting live SG-to-SG referencing. NACLs are **stateless**, ordered allow/deny guardrails evaluated only at *subnet boundaries* (same-subnet flows bypass NACLs) and require explicit outbound ephemeral return ports (`1024–65535`). Inspect ENA counters (`ethtool -S eth0`): `conntrack_allowance_exceeded` silently drops new SG flows, and `linklocal_allowance_exceeded` flags breaching the **1,024 pps/ENI** VPC DNS cap.

```text
AWS EGRESS & PRIVATE ENDPOINT COST PATHS
========================================
  Private Subnet Workload
     ├──► 0.0.0.0/0 ──► NAT GW ($0.045/GB + 55k SNAT cap)
     ├──► S3 / DDB  ──► Gateway Endpoint ($0/GB, route!)
     ├──► AWS/SaaS  ──► Interface EP / PrivateLink
     │                  ($0.01/GB, ENI, overlap-safe)
     └──► IPv6 out  ──► Egress-Only IGW ($0/GB, stateful)
```

### NAT Exhaustion, VPC Interconnects & Cross-AZ Cost Traps

- **NAT Gateway SNAT Exhaustion:** AWS NAT Gateways cap at **55,000 concurrent connections** per `(NAT IP, dst IP, dst port, proto)` triple and drop idle sockets after **350 seconds** (keep HikariCP/HTTP pool idle <350 s). Routing 50 TB/month of S3 traffic through NAT instead of a free Gateway Endpoint wastes **$2,250/month**. Mitigate SNAT exhaustion via PrivateLink, smaller per-pod connection pools, or secondary NAT IPs (up to 8 × 55k).
- **VPC Interconnect Selection:**

| Mechanism | Topology & Scale | Key Trade-off & Gotcha |
|---|---|---|
| **VPC Peering** | Point-to-point, free/hr | Strictly **non-transitive**; `n(n−1)/2` wall >10 VPCs |
| **Transit GW** | Hub-and-spoke (~5k VPCs) | $0.05/att/hr + $0.02/GB; enable **Appliance Mode** or stateful firewalls drop asymmetric AZ flows |
| **PrivateLink** | Unidirectional 1-service | Solves **CIDR overlap**; enable **PROXY v2 TLV** to preserve consumer identity |

- **Cross-AZ Cost Trap (~$0.01/GB *each way* = $0.02/GB):** Sustained 1 MB/s cross-AZ costs ~$52/month, often exceeding compute bills on stateful systems. Also watch Network Load Balancer (NLB) cross-zone billing (free on ALB, billed on NLB):

```text
3-AZ KAFKA CROSS-AZ BILL (100 MB/s INGEST, RF=3, 2 CGs)
=======================================================
  Produce → leader (2/3 cross-AZ):      66.7 MB/s
  Replication → 2 followers:           200.0 MB/s
  Consume × 2 groups (2/3 cross-AZ):   133.3 MB/s
  Total: 400 MB/s × 2.59M s × $0.02 ≈ $20,736/month
  Fix: KIP-392 client.rack removes 133.3 MB/s (-$6.9k)
```

---

## 6.2 Container, Mesh & Kernel-Bypass Dataplanes

Kubernetes requires a flat, NAT-free pod IP space wired by a Container Network Interface (CNI) plugin (`veth` pairs or Linux 6.7+ `netkit`), while `Service` ClusterIPs are client-node rewrite rules driven by `EndpointSlice` watches—progressing from `O(S)` iptables chains to `O(1)` nftables verdict maps and eBPF hash maps. See [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md) for deep CNI, `kube-proxy`, and Gateway API internals.

### Service Mesh Dataplanes: Sidecar vs. Ambient vs. Cilium eBPF

```text
EAST-WEST MESH DATAPLANE ARCHITECTURES
======================================
1. SIDECAR (Istio classic / Linkerd):
   [App]─►[Envoy] ═══ mTLS ═══► [Envoy]─►[App]
   (2 proxy hops, per-pod RAM/CPU + CFS throttling)

2. AMBIENT MESH (Istio GA — L4/L7 split):
   [App]─►[Node ztunnel]═HBONE═►(opt L7 Waypoint)
                        ═HBONE═►[Node ztunnel]─►[App]
   (Rust L4 per-node proxy + opt-in per-ns Envoy)

3. CILIUM eBPF (Socket-LB + Node Encryption):
   [App]─connect4() BPF rewrite─►WireGuard─►[App]
   (0 L4 proxies, no kube-proxy/conntrack; node Envoy L7)
```

| Dimension | Sidecar Mesh | Istio Ambient | Cilium eBPF |
|---|---|---|---|
| **L4 / L7 Proxy** | Envoy/Rust per pod | `ztunnel` / `waypoint` | eBPF / node Envoy |
| **mTLS Scope** | Workload ↔ Workload | Workload (HBONE :15008) | Node WireGuard + SPIFFE |
| **Cost Tax** | +20–40% cluster CPU | +4–6% (~5–10× less) | ~1% at L3/L4 |
| **Blast Radius** | Single pod | Whole node (`ztunnel`) | Node + kernel |

- **Sidecar Tax, Retries & Native Sidecars:** Sidecars share pod CFS CPU quotas (stalling p99 during GC/bursts) and push `O(P·S·E)` xDS configs unless bounded by `Sidecar` resources. Beware layered retries (`M = r^d`—3 attempts × 3 hops = 27× load; enforce **retry budgets** at one layer). Kubernetes 1.33+ **native sidecars** (`initContainers` with `restartPolicy: Always`) eliminate startup and Job-exit races.
- **Ambient & Cilium Trade-offs:** Both use **SPIFFE/SPIRE** attested workload identities (`spiffe://cluster.local/ns/prod/sa/payments` via `SO_PEERCRED`, eliminating static secrets). Ambient shifts 90% of mesh duties (mTLS, L4 authz via TPROXY + HTTP/2 CONNECT **HBONE**) into a shared node Rust `ztunnel`, making L7 `waypoint` proxies opt-in (adding a 3rd hop when enabled). Cilium eliminates `kube-proxy` via `cgroup/connect4` **socket-level load balancing** (rewriting VIP→Pod IP at `connect()`—zero conntrack) with **Hubble** flow visibility; since eBPF's verifier forbids TLS state machines, Cilium pairs kernel WireGuard/IPsec with a per-node Envoy for L7.

### Kernel Bypass Selection & Live Triage

Kernel networking costs ~2,000–3,000 fixed cycles/packet (syscalls, `sk_buff`, softirqs). By Amdahl's law, `speedup_max = (K_kernel + W) ÷ (K_bypass + W)`: when app work `W` takes milliseconds (typical JVM/JSON services where the kernel is <0.5% of latency), bypass delivers **zero gain**. Reserve bypass for line-rate packet infrastructure (>10 Mpps/core) or microsecond tail-latency trading/AI fabrics:

| Rung | Mechanism | Linux Stack? | Best For |
|---|---|---|---|
| **0: Tuned** | RSS, `SO_REUSEPORT`, `io_uring`/`zcrx` | Full stack | All business & JVM APIs |
| **1–2: XDP** | Driver eBPF / `AF_XDP` carve-out | Shared NIC | L4 LBs (Katran), DDoS, hot feeds |
| **3: DPDK** | Poll-mode driver (100% pinned cores) | **Amputated** | Appliances, routers, HFT |
| **3b: RDMA** | One-sided NIC-to-NIC memory ops | Setup only | AI/GPU collectives (RoCEv2/IB) |

Deep kernel mechanics (eBPF verifier, XDP hooks, `AF_XDP` UMEM rings, DPDK PMDs) live in [OS Fundamentals Ch 14–15](../os-fundamentals/04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md).

```bash
# Live triage across L4 LB, Cloud VPC & Mesh dataplanes
ipvsadm -Ln --stats                  # L4 Maglev counters
ethtool -S eth0 | grep exceeded      # VPC conntrack/DNS
istioctl proxy-status                # xDS sync / STALE
hubble observe --verdict DROPPED     # eBPF policy drops
```

---

# Module 7: Datacenter Fabrics (Clos/ECMP) & AI Cluster Networking

## 7.1 Leaf-Spine Clos Fabric, ECMP & TCP Incast

Three-tier enterprise networks (Access → Aggregation → Core) collapsed when datacenter traffic inverted from north-south to ~10:1 east-west (Kafka rebalances, Spark shuffles, microservice fan-out). **Spanning Tree Protocol (STP)** prevented Layer 2 loops by blocking half of all redundant uplinks—wasting 50% of cable spend while turning one broadcast storm into a cluster-wide outage.

Modern datacenters deploy a **folded 3-stage Clos** (**Leaf-Spine**) routed end-to-end with external **Border Gateway Protocol (eBGP)** unnumbered (IPv6 `fe80::/64` link-local peering + RFC 8950 IPv4-over-IPv6 next-hops, `bestpath as-path multipath-relax`, and **Bidirectional Forwarding Detection (BFD)** for ~150 ms failover):

```text
  SPINE TIER (S spines: 1 spine fails = 1/S loss)
  [ S1 ]      [ S2 ]      [ S3 ]      [ S4 ]
    |\          |\          |\          |\
    | \_________|_\_________|_\_________|_\
    |  \  ______|  \  ______|  \  ______|  \
    |   \/      |   \/      |   \/      |   \
  [ LEAF 1 ]  [ LEAF 2 ]  [ LEAF 3 ]  [ LEAF 4 ]
     |  |        |  |        |  |        |  |
   servers     servers     servers     servers

  • Every leaf connects to EVERY spine (uniform 2 hops)
  • Capacity scales additively; S ≥ 16 keeps loss ≤ 6.3%
```

**Oversubscription & Bisection Arithmetic:** On a Top-of-Rack (ToR) leaf with `d` downlinks at rate `r_down` and `u` uplinks at `r_up`:
- `OSR_leaf = (d × r_down) ÷ (u × r_up)` — ratios multiply across tiers (**1:1** non-blocking for AI/shuffle vs **3:1** typical for web tiers).
- `BW_bisect = (H × r_host) ÷ (2 × OSR_endtoend)` for `H` hosts. In a 3-tier Clos of `k`-port switches, host count scales as `k³ ÷ 4`: higher switch radix `k` collapses tiers and slashes optical spend.

**Equal-Cost Multi-Path (ECMP) & Elephant Collisions:** Switches choose an uplink by hashing the 5-tuple (`src IP, dst IP, proto, src port, dst port`) so packets stay in order (reordering triggers TCP duplicate-ACK fast-retransmits and RoCEv2 go-back-N stalls).

```text
  ECMP ELEPHANT COLLISION (m = 8 flows on 8 uplinks)
  Expected idle uplinks = 8 × (7/8)^8 ≈ 2.75 links!

  Uplink 0: [░░░░░░░░░░]   0% idle
  Uplink 1: [█████░░░░░]  50% flow A (100G)
  Uplink 2: [██████████] 100% flow B + flow C (50G ea)
  Uplink 3: [░░░░░░░░░░]   0% idle
  → Barrier job finishes at slowest flow's speed (50%)!
```

- **ECMP fixes:** Set per-device hash seeds (prevents cross-tier **polarization**), enable resilient/consistent ECMP (optic failure moves `1/m` flows instead of ~97%), hash inner headers into outer UDP source port for VXLAN/Geneve tunnels, or use **flowlet Dynamic Load Balancing (DLB)** (re-hash after a 50–200 µs silence gap).

**TCP Incast:** In partition-aggregate reads (search, storage, fan-out RPCs), `N` workers reply simultaneously to one aggregator, overflowing shallow ToR SRAM (~3–5 KB/Gb/s and shrinking per ASIC generation):

```text
  40 workers × 64 KB = 2.56 MB burst (819 µs @ 25G)
           │
           ▼  hits 512 KB ToR egress queue
  ~2 MB tail-dropped → no trailing pkts for dup-ACKs
           │
           ▼  Linux TCP_RTO_MIN = 200 ms cliff!
  819 µs transfer → 200.8 ms (0.4% link goodput)
```

- **Fixes (cheapest first):** Lower per-route `rto_min` to 5 ms (`ip route change ... rto_min 5ms`), enable **Explicit Congestion Notification (ECN)** + **Data Center TCP (DCTCP)** (proportional window cuts before queues fill), and bound app fan-out (`Semaphore` / Reactor `flatMap(..., 8)`). Never trust 30 s SNMP averages—a 2 MB buffer fills in 20 µs at 800G; stream gNMI peak queue watermarks instead.

**400G/800G Interconnects:** At scale, optics outcost switches (~$375/module × 262k optics ≈ $98M in a 3-tier 800G Clos). Keep intra-rack links on passive copper and use port breakouts (1×800G → 2×400G / 4×200G):

| Media (800G class) | Reach | Power/End | Primary Role |
|---|---|---|---|
| Passive DAC (copper) | 1–3 m | ~0 W | Intra-rack GPU/host → ToR |
| Multimode SR8 / AOC | 30–100 m | 13–15 W | Adjacent racks, pod uplinks |
| Single-mode DR8 | 500 m | 16–18 W | Spine/super-spine fabric |
| Co-Packaged Optics | 500 m+ | ~5× lower | Next-gen high-radix switches |

## 7.2 AI Cluster Networking (Training & Inference)

Synchronous LLM training executes a hard barrier across `N` GPUs every step, so step time is `max` across ranks (`μ + σ·√(2·ln N)`). One 10 ms straggler stall per step burns 6 hours on a 100k-GPU run—making AI fabrics a **tail-variance** problem (see [LLM Engineering Ch 23](../llm-engineering/05-gpu-systems-and-parallelism/23-gpu-architecture-and-memory-hierarchy.md)).

**Collective Communication Patterns:**
- **All-Reduce (`Reduce-Scatter + All-Gather`):** Moves `2(N−1)/N × S` bytes per rank (measure hardware `busbw = (S ÷ T) × 2(N−1)/N`; healthy clusters hit >80% inter-node line rate). **Ring** is bandwidth-optimal (`2S/B`) for large data-parallel gradients; **Double Binary Tree** and **Parallel Aggregated Trees (PAT)** slash latency from `O(N)` to `O(log N)` for small tensors; switch-assisted **SHARP / NVLink SHARP (NVLS)** reduces in-network to halve wire trips.
- **All-Gather & Reduce-Scatter:** Core of sharded training (FSDP/ZeRO-3), shifting traffic from one bulk sync to per-layer small collectives sensitive to message latency.
- **All-to-All:** Drives **Mixture-of-Experts (MoE)** token dispatch/combine. No algorithmic reduction exists—every rank sends unique data to every peer simultaneously, creating data-dependent permutation incast and tiny-message rate bottlenecks (solved by GPU-initiated RDMA like NCCL Device API / IBGDA).
- **Disaggregated Inference & Checkpoints:** Serving pools stream gigabytes of KV cache (`2 × L × H_kv × d_head × p`) layer-by-layer from Prefill to Decode over RDMA (needs ≥200 Gb/s per GPU, sharded across TP ranks). Keep multi-TB async checkpoints on a **physically separate storage fabric** so checkpoint flushes never inject jitter into backend collectives.

**GPUDirect RDMA & Rail-Optimized Topologies:** **Remote Direct Memory Access (RDMA)** with **GPUDirect RDMA** lets the NIC DMA straight into GPU High Bandwidth Memory (HBM) over PCIe—zero host RAM copies, zero CPU involvement (verify `PIX/PXB` in `nvidia-smi topo -m`, disable BIOS PCIe **Access Control Services (ACS)**, and ensure `nvidia_peermem` is loaded, or NCCL silently falls back to host staging at half speed).

Because intra-rack **NVLink72** (~1.8 TB/s per GPU) outperforms an 800G NIC by ~9–20×, **Tensor Parallelism (TP)** must stay inside the scale-up domain. Scale-out wires GPU `k` of every 8-GPU node into **Rail Leaf `k`**, keeping Data-Parallel (DP) All-Reduce single-hop without spine traversal:

```text
           [ SPINE (cross-rail / MoE only) ]
             /        |        |        \
         [RAIL 0]  [RAIL 1] ...     [RAIL 7]
          /  |      /  |             /  |
  Node A: G0 |─────G1  |───NVLink───G7  |  (TP inside)
  Node B:    G0─────── G1──NVLink────── G7
          ▲
          └── DP All-Reduce {A.G0, B.G0} = 1 leaf hop!
```

| Fabric | Lossless / CC | Multipath | Trade-off |
|---|---|---|---|
| **InfiniBand** | Link-level credits (0 drops) | Adaptive routing + SHARP | Lowest jitter; high cost, single-vendor |
| **RoCEv2** | PFC + ECN + DCQCN (retrofit) | ECMP / QP spray / E-ECMP | Commodity Ethernet; fragile PFC tuning |
| **Ultra Ethernet (`UEC 1.0`)** | AI-tuned CC + pacing | **Per-packet spraying** + NIC reorder | Open standard; kills ECMP & PFC limits |

**RoCEv2's Fragile Lossless Triad vs `UEC 1.0`:** Ethernet is lossy by design, so **RDMA over Converged Ethernet v2 (RoCEv2)** retrofits losslessness via **Priority-based Flow Control (PFC)** (hop-by-hop PAUSE frames per traffic class), **ECN** marking at switches, and **Data Center Quantized Congestion Notification (DCQCN)** (receiver sends high-priority CNPs to rate-limit the sender NIC).

```text
  PFC CYCLIC DEADLOCK          UEC 1.0 PACKET SPRAYING
  [Sw A] ◄─PAUSE─ [Sw B]       Sender NIC sprays pkts
    │               ▲          across ALL spine paths
  PAUSE           PAUSE         ┌─► [S1] ─┐
    ▼               │          ─┼─► [S2] ─┼─► Dst NIC
  [Sw D] ─PAUSE─► [Sw C]        └─► [S3] ─┘  (reorders
  (0 drops, 0 throughput!)                   in hardware)
```

- **PFC failure modes:** Pausing an entire priority class causes head-of-line blocking, backpressure congestion spreading across pods, firmware pause storms, and cyclic **PFC deadlocks** on link-failure detours (always enable PFC watchdogs, enforce up-down routing, and set ECN thresholds well below PFC XOFF; 800G links also lock ~150 KB/port of SRAM just for pause headroom). In production, Meta even dropped DCQCN for collective-level Clear-to-Send admission control + QP-aware hashing.
- **`UEC 1.0` breakthrough:** Breaks single-path ordering by **spraying packets across every fabric path** with out-of-order completion in the NIC—eliminating elephant-flow ECMP collisions and PFC deadlocks at massive GPU cluster scale.

---

# Module 8: Tail Latency, Network Security, Java Networking & Debugging Playbook

## 8.1 Tail Latency & Distributed Resilience

In an M/M/1 queue with service time `S` and utilization `ρ = λ ÷ μ`, mean latency is `T = S ÷ (1 − ρ)` and `p99 ≈ 6.6 × p50`. Above the knee at **ρ ≈ 0.7**, a 10% traffic bump can double latency, and bimodal cache hit/miss paths inflate queueing by `(1 + CV²) ÷ 2` (Pollaczek–Khinchine). Microservice **fan-out** across `N` shards amplifies any leaf tail probability `q`:

```text
  P(parent slow) = 1 − (1 − q)^N   (leaf tail q = 1%)

    N =  10 shards →  9.6% slow requests
    N = 100 shards → 63.4% slow (parent p50 = leaf p99.3)
    N = 500 shards → 99.3% slow
```

Always load-test with open-loop generators (`wrk2`, `k6` constant-arrival-rate) to avoid **coordinated omission**, and aggregate Prometheus **histograms** (never average per-pod p99s).

**Timeout Budgets & Deadline Propagation:** Configure distinct **connect** (~500 ms), **read/idle**, and **end-to-end total** timeouts. Uniform 10 s timeouts let deep services burn CPU after the gateway already returned `504`. Propagate remaining time (`grpc-timeout` or relative-ms headers—immune to clock skew):
- `B_out = min(B_in − elapsed − slack, cap_local)`
- Drop requests on ingress if `B_in < your p50` (deadline-aware admission control).

**Retries, Full Jitter & Metastable Retry Storms:** Only auto-retry *provably unexecuted* failures (`ConnectException`, HTTP/2 `REFUSED_STREAM`) or idempotent calls carrying a client-generated `Idempotency-Key` (never blindly retry `SocketTimeoutException` on `POST /payments`).
- **Exponential Backoff + Full Jitter:** `delay(n) = uniform(0, min(cap, base × 2^n))` converts synchronized failure spikes into a flat arrival rate.
- **Retry at ONE layer only:** 3 attempts across 4 hops multiplies load by `3⁴ = 81×`.
- **Retry Budgets & Metastability:** With `k` total attempts, any service at `C ÷ k < λ < C` is **metastable**—at `k = 3`, anything above **33% utilization** can lock into a self-sustaining retry storm after a transient blip (100% CPU, 0% goodput as every queued response expires before completion):

```text
  Goodput
   C ┤      ╭─────● Good equilibrium (A = λ)
     │    ╭─╯
     │  ╭─╯         Transient blip shoves load right;
     │╭─╯           removing blip does NOT recover!
     ╰┼───────┬─────────● Bad equilibrium (A = λ·k,
      λ       C        λ·k                 0% goodput)
```

- **Prevent & escape:** Cap retries at **≤10–20%** of live traffic via ratio budgets (Envoy/Linkerd) or token buckets (gRPC/AWS SDK), and emit server pushback (`Retry-After`, `grpc-retry-pushback-ms: -1`). Escape runbook: (1) zero retry budgets dynamically → (2) shed load at edge → (3) drain expired queues → (4) ramp traffic back in stages.

**Hedged Requests:** Send a backup request to another replica once primary exceeds p95 (`~5%` extra load). Independent tails square (`P(slow)²`—turning single-call p90 into hedged p99; **tied requests** cancel the twin on dequeue to avoid duplicate work). Hedge *only* against per-replica variance (GC, CFS throttle), never fleet overload or slow queries, and charge hedges against your retry budget.

**Circuit Breakers, Bulkheads & Adaptive Load Shedding:**
- **Circuit Breakers** turn slow failures into fast failures—always tune `slowCallDurationThreshold` + `slowCallRateThreshold` (Resilience4j defaults of 60 s / 100% miss latency brownouts). Nest as `Retry(CircuitBreaker(TimeLimiter(Bulkhead(call))))`.
- **Bulkheads:** Isolate queues per downstream (`SemaphoreBulkhead` on virtual threads; drop `ThreadPoolBulkhead`).
- **Queue-Sojourn Load Shedding (Not CPU):** CPU lags and lies under Kubernetes CFS throttling (`container_cpu_cfs_throttled_seconds_total`). Use **Controlled Delay (CoDel)** + **Adaptive LIFO** and **Little's Law (`L = λ × W`)** concurrency limits:

```text
  CoDel: queue non-empty for 100 ms? → drop waits > 5 ms
  Adaptive LIFO: under overload, pop NEWEST request
    [old: waited 2s, dead] ... [new: waited 3ms, LIVE ◄]

  Adaptive Concurrency (Envoy / Netflix gradient AIMD):
    limit_new = (minRTT ÷ sampleRTT) × limit + √limit
```

Shed low-priority traffic first (`SHEDDABLE` analytics/prefetch before writes/payments), and **never shed health checks**.

## 8.2 Network Security Essentials

Network attacks exploit **cost asymmetry**, **ambient authority**, or **location-as-identity**:

| Class | Classic Attack Vectors | Durable Defense |
|---|---|---|
| **L3/L4 Volumetric** | UDP DNS/CLDAP/memcached amp (up to 51,000×) | Global **Anycast** (`attack ÷ N × skew`) + **XDP** driver drops |
| **L4 Protocol** | SYN flood (`Q = λ·T`: 0.5 Mb/s fills 4k queue) | Stateless **SYN cookies** (`tcp_syncookies=1`), conntrack cap |
| **L7 Application** | HTTP/2 Rapid Reset & MadeYouReset, DB floods | **WAF** (OWASP CRS PL1) + cost-weighted rate & concurrency limits |

- **Zero-Trust & mTLS:** Retire flat subnet rules (`10.0.0.0/8 → 5432`). Use **SPIFFE/SPIRE** (kernel/kubelet PID attestation minting ~1-hour X.509 SVIDs) for **mutual TLS (mTLS)** so identity follows the workload, not ephemeral pod IPs.
- **WireGuard VPN:** ~4,000 lines in Linux kernel (vs ~400k for IPsec). Uses a fixed 1-RTT **Noise_IK** handshake (`Curve25519` + `ChaCha20-Poly1305`), stays silent to port scanners, uses `mac1/mac2` anti-DoS cookies, sets default MTU to **1420** (`1500 − 40 IPv6 − 8 UDP − 32 WG`; `PersistentKeepalive = 25` behind NAT), and fuses routing + ACL via **cryptokey routing**:

```text
  WireGuard Inbound Packet (UDP 51820)
    │
    ├─ 1. Verify mac1 (and mac2 cookie under load)
    ├─ 2. Decrypt ChaCha20-Poly1305 with peer key
    └─ 3. Check inner src IP ∈ peer's allowed_ips
          → mismatch? DROP (spoofing impossible!)
```

- **Egress Filtering & SSRF Defense:** Default-deny outbound egress (`NetworkPolicy`), force DNS through logged internal resolvers (alert on unique-subdomain cardinality to catch DNS tunneling), and defeat **Server-Side Request Forgery (SSRF)** against cloud metadata (`169.254.169.254` → enforce **IMDSv2** `PUT` token + IP hop limit 1). In app code: allowlist scheme/host/port, resolve DNS *once*, reject private/link-local/CGNAT CIDRs, **connect directly to the validated IP** with original `Host`/SNI (kills DNS rebinding TOCTOU), and disable redirects.

## 8.3 Java & Spring Networking Gotchas

1. **JVM DNS Caching & Failover Trap:** `networkaddress.cache.ttl` (default 30 s) and `negative.ttl` (default 10 s) are **security properties**—passing `-Dnetworkaddress.cache.ttl=5` is a silent no-op! Set them via `java.security` or `-Djava.security.properties=/etc/dns.props`:

```properties
# /etc/dns.props (pass via -Djava.security.properties=...)
networkaddress.cache.ttl=5           # ceiling on stale IP
networkaddress.cache.negative.ttl=1  # blip != 10s outage
networkaddress.cache.stale.ttl=30    # survive DNS outage
```

   Crucially, any connection pool without `maxLifeTime` pins a dead IP *forever* across DNS failover. In Kubernetes, default `ndots:5` multiplies one relative lookup into 10 queries (use `ndots:2` or trailing dots).
2. **HTTP Pool Tuning & the ALB 60s `502` Race:**

```text
  t=60.000s  ALB idle timer fires → sends FIN ──┐
  t=60.001s  JVM leases idle conn → writes req  │ RACE!
  t=60.002s  FIN lands → PrematureClose / 502 ◄─┘
```

```java
// Reactor Netty / Spring WebClient safe defaults
ConnectionProvider.builder("pricing")
    .maxConnections(40)              // Little's Law
    .pendingAcquireTimeout(Duration.ofMillis(25))
    .maxIdleTime(Duration.ofSeconds(20)) // < ALB 60s
    .maxLifeTime(Duration.ofMinutes(5))  // DNS failover
    .evictInBackground(Duration.ofSeconds(30))
    .lifo().build();                 // age out cold conns
```

   - Raise Apache HC5's `maxConnPerRoute` (defaults to **5**!), slash Reactor Netty's `pendingAcquireTimeout` from **45 s** to ~25 ms, and always set a total call timeout (`HttpRequest.timeout` / OkHttp `callTimeout` / `Mono.timeout`).
3. **Netty Off-Heap `DirectByteBuffer` Leaks:** Pooled `ByteBuf`s are reference-counted; missed `release()` causes `OutOfDirectMemoryError` or container OOM-kills (Netty defaults direct cap to `-Xmx`!). Run `-Dio.netty.leakDetection.level=PARANOID` in CI (`SIMPLE` in prod), enforce `Channel.isWritable()` watermarks, and check native `epoll` classifier (`linux-aarch_64` on ARM/Graviton).
4. **JDK 25 LTS / JDK 27 Virtual Threads vs Netty:** `Thread.ofVirtual()` parks blocked sockets onto carrier `epoll` (`sun.nio.ch.Poller`), and **JEP 491** unpinned `synchronized` blocks—letting blocking Spring MVC + `RestClient` scale cleanly to ~100k connections without callback spaghetti (profile tails with `jfr print --events jdk.SocketRead`, `jdk.VirtualThreadPinned`, and `async-profiler -e wall`).

| Concurrency / Workload | Best Java I/O Model | Key Guardrail |
|---|---|---|
| < 5k connections | Platform threads | Bounded Tomcat pool |
| 5k – 100k blocking RPC | **JDK 25/27 Virtual Threads** | `Semaphore` bulkhead per dep! |
| > 100k or < 4 KB/conn | Netty + `epoll` / `io_uring` | `ByteBuf` leaks + `isWritable` |

## 8.4 Live Debugging Toolkit & 60-Second Cheat Sheet

Follow the bisection ladder: check blast radius, `curl -w` phase ledger, and `ss` / `nstat` counters first—reach for `tcpdump` **fourth**. In captures, read the **gaps** (who stalled?), remember `win 0` proves the *receiving app* stopped reading, and capture from `SYN` so window-scale factors are visible.

```bash
# Phase ledger (values are CUMULATIVE — subtract prev!)
curl -sSo /dev/null -w \
  "dns:%{time_namelookup} tcp:%{time_connect}\
 tls:%{time_appconnect} ttfb:%{time_starttransfer}\
 tot:%{time_total}\n" https://api.svc/health

# Kubernetes pod capture without privileges in the pod:
kubectl debug -it POD --image=nicolaka/netshoot \
  --profile=netadmin --target=APP -- tcpdump -i eth0 -nn
```

| Command | Proves / Catches |
|---|---|
| `dig +trace +tries=1 svc.dom` | Broken delegation, stub cache vs real TTL |
| `curl -sSo /dev/null -w ...` | DNS / TCP / TLS / server-think / body split |
| `ss -tinmp dst 10.0.2.9` | `rtt/minrtt`, `cwnd`, `Send-Q`, `skmem` drops |
| `nstat -n; sleep 10; nstat` | `TCPSynRetrans`, `TCPTimeouts`, `ListenDrops` |
| `ip route get 10.0.2.9` | Actual egress NIC, next-hop, cached PMTU |
| `conntrack -S` | `insert_failed` / conntrack table exhaustion |
| `mtr -n --tcp -P 443 host` | Path latency (ignore mid-hop ICMP loss!) |
| `openssl s_client -showcerts` | Missing intermediate cert, ALPN, ticket reuse |
| `tcpdump -i any -nn -ttt ...` | Ground-truth wire gaps, RSTs, retransmits |
| `ethtool -S eth0 \| grep all` | Cloud hypervisor ENA `*_allowance_exceeded` |

**60-Second Networking Mastery Cheat Sheet:**
1. **Clos & ECMP:** Capacity is topology (`1/S` spine blast radius); utilization is hashing—watch elephant collisions, polarization, and shallow-buffer incast (`rto_min 5ms` + DCTCP + bounded fan-out).
2. **AI Fabrics:** Barrier step time is `max` across GPUs; keep TP inside NVLink, align DP to rails, isolate checkpoint storage, and plan beyond single-path RoCEv2/PFC toward `UEC 1.0` packet spraying.
3. **Tail Latency:** Above `ρ ≈ 0.7`, queues explode; fan-out multiplies tails (`1 − (1 − q)^N`). Propagate remaining deadlines, use full jitter, retry at one layer with ≤10–20% retry budgets, and shed via CoDel/LIFO.
4. **DDoS & Security:** Destroy cost asymmetry (SYN cookies, Anycast + XDP, cost-weighted L7 limits); replace IP allowlists with SPIFFE mTLS, WireGuard (`MTU 1420`), default-deny egress, and pinned-IP SSRF defense + IMDSv2.
5. **JVM Networking:** Set `networkaddress.cache.ttl` as a *security* property, bound `maxLifeTime` for failover, keep `maxIdleTime` < ALB 60 s, leak-test Netty `ByteBuf`s, and pair JDK 25/27 virtual threads with `Semaphore` bulkheads.
6. **Observability:** Separate `minrtt` (path change) from `rtt − minrtt` (queueing); alert on `TCPSynRetrans ÷ TcpActiveOpens` and `conntrack` saturation, not average bandwidth.
7. **Cloud & K8s Blind Spots:** Check `ethtool -S` for ENA `*_allowance_exceeded` drops, `iflink → ifindex` to capture pod veths from the host, and `cfs_throttled_seconds` for 100 ms sawtooth latency.
8. **First Rule of Triage:** Compute `(T_obs − T_server) ÷ minrtt`; if it doesn't match the protocol's round-trip count, stop blaming the wire and profile the app.

---

**Index:** [Reading Docs](README.md) | **Related:** [OS Fundamentals](../os-fundamentals/README.md) · [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md)
