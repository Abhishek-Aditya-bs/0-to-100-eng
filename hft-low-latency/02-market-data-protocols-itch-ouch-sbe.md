[← HFT & Low-Latency Index](README.md) · Chapter 02 of 06

# 02. Market Data Protocols: ITCH, OUCH & SBE

> **Exchange wire protocols are deliberately dumb—fixed-offset binary structs with zero self-description—because parsing 10M+ messages/sec inside a nanosecond budget requires decoding to be a pointer-offset load, never a scan.** Everything else (readability, compression, self-description) is sacrificed to three goals in strict order: detect data loss, decode via fixed arithmetic, and evolve schemas safely.

---

## 1. The Engineering Problem

In a typical backend microservice consuming Kafka, JSON arrives, a parser builds heap objects, and the garbage collector sweeps them away. At a few thousand messages/sec, nobody profiles it. Now scale to US equity and options opens: the Options Price Reporting Authority (OPRA) shards options quotes across **96 multicast lines** (expanded from 48 lines in 2024, with dynamic symbol rebalancing across 2026) because no single channel or CPU core can absorb the tape.

Three assumptions shatter simultaneously at market open:

1. **Text parsing explodes branch budgets.** Classic Financial Information eXchange (FIX) uses ASCII `tag=value` pairs separated by Start-of-Header (`SOH`, `0x01`)—roughly 150–250 bytes per order (`8=FIX.4.2|...|35=D|55=AAPL|54=1|38=100|44=234.56|10=...|`). Unordered tags force delimiter scanning, ASCII-to-int conversion, and a second pass for length and checksum (~100 branches vs a handful of loads).
2. **Allocation triggers mid-day stalls.** Allocating one object per message at 1M+ messages/sec turns into a Garbage Collection (GC) pause while the market moves. Low-latency feed handlers eliminate allocations entirely instead of tuning GC.
3. **Multicast loss corrupts state silently.** User Datagram Protocol (UDP) multicast has no replay or delivery guarantee. Drop packet 1,000,004 and a cancelled order stays on your book—you fire orders into phantom liquidity. **A wrong book costs far more than a slow one.**

Physics proves why a 1 µs decoder is fatal. Light in single-mode fiber travels at `299,792.458 ÷ 1.4675 ≈ 204,288 km/s` (**≈ 4.9 µs/km**, or ~490 ns across a 100 m co-location hall; see [OS Fundamentals Ch 19](../os-fundamentals/06-low-latency-labs-and-drills/19-hft-networking-wire-to-trade.md)). Serialization delay (`frame_bytes × 8 ÷ link_Gbit/s`) for a 122-byte frame is **98 ns** on 10 GbE, **39 ns** on 25 GbE, and **10 ns** on 100 GbE (1,214 / 486 / 121 ns for 1,518 B). At co-location distances, a 1 µs software parser doubles total path latency; a 10–50 ns binary decoder disappears into noise.

Packing multiple messages per UDP packet trades bandwidth for latency. Each MoldUDP64 packet carries **86 bytes of fixed overhead** (20 B MoldUDP64 + 8 B UDP + 20 B IPv4 + 14 B Ethernet + 4 B FCS + 20 B preamble/inter-frame gap). At 1M/sec of 38 B framed ITCH messages:

| Packing | Frame Size | Packets/sec | Wire Rate |
|---|---|---|---|
| 1 msg / pkt | 124 B | 1,000,000 | 0.99 Gbit/s |
| 10 msgs / pkt | 466 B | 100,000 | 0.37 Gbit/s |

Packing 10 messages cuts bandwidth by 63% and packet rate by 90%, but message #1 stalls waiting for message #10. That is why Nasdaq's Field-Programmable Gate Array (FPGA) TotalView-ITCH feed in Carteret, NJ is explicitly *unshaped* and requires 10G/40G links to survive microbursts without drops.

---

## 2. The Mental Model in One Picture

Exchange connectivity splits into two asymmetric stacks: **one-to-many lossy multicast** outbound for market data, and **one-to-one reliable TCP** inbound for order entry.

```text
  OUTBOUND MARKET DATA (1 -> many, lossy, fair fan-out)
  +----------------------------------------------------+
  | Nasdaq ITCH 5.0 (19-50B) | CME MDP 3.0 (SBE msgs)  |
  +--------------------------+-------------------------+
  | MoldUDP64 (20B hdr:      | CME 12B pkt hdr:        |
  |  sess 10, seq 8, cnt 2)  |  seq(4) + sendTime(8)   |
  +--------------------------+-------------------------+
  | UDP Multicast (disjoint A + B feeds, no TCP retry) |
  +----------------------------------------------------+

  INBOUND ORDER ENTRY (1 -> 1, reliable, exactly-once)
  +----------------------------------------------------+
  | Nasdaq OUCH 5.0 (47B+TLV)| CME iLink 3 (SBE msgs)  |
  +--------------------------+-------------------------+
  | SoupBinTCP (2B len +     | FIXP Binary Session     |
  |  1B type, implied seq)   | (standard framing)      |
  +--------------------------+-------------------------+
  | TCP (single logged-in port; TCP handles retransmit)|
  +----------------------------------------------------+
```

**Why multicast?** Sending individual Transmission Control Protocol (TCP) streams to 400 subscribers serializes transmission—subscriber #400 gets every tick measurably later than #1. IP multicast sends each packet *once* and lets switches fan it out with near-zero skew across the cage.

**Feed granularity defines what strategies can run:**

| Feed Type | Wire Vol | Queue Pos | Typical Consumer |
|---|---|---|---|
| MBO (order-by-order) | Highest | Exact | Market makers, HFT |
| MBP (price levels) | 5–20× less | Estimate | Risk, exec algos |
| Top-of-Book (SIP) | Lowest | None | Retail, display |

On a price-time priority book, passive fills depend on `queue_ahead = Σ shares of earlier orders at my price`. Only **Market By Order (MBO)** (e.g., Nasdaq TotalView-ITCH) assigns each order an identity so you can compute queue position. **Market By Price (MBP)** is a lossy `GROUP BY price, SUM(qty)` materialized view; the Securities Information Processor (SIP) publishes consolidated National Best Bid and Offer (NBBO) top-of-book.

---

## 3. How It Actually Works

### 3.1 Framing: MoldUDP64 vs SoupBinTCP

**MoldUDP64** (v1.00) wraps ITCH messages in a 20-byte big-endian header: `Session` (10 B ASCII, daily stream ID), `Sequence Number` (8 B, sequence of the *first* message), and `Message Count` (2 B), followed by `Count` blocks of `[2 B length][ITCH payload]`.

```text
  MoldUDP64 Packet (3 msgs: 36B, 19B, 23B -> 104B total)
  +---------------+--------------+----------+
  | Session (10B) | Seq=N (8B)   | Cnt=3(2B)|  20B hdr
  +---------------+--------------+----------+
  | len=0x0024(2B)| ITCH 'A' (36B)          |  seq N
  +---------------+-------------------------+
  | len=0x0013(2B)| ITCH 'D' (19B)          |  seq N+1
  +---------------+-------------------------+
  | len=0x0017(2B)| ITCH 'X' (23B)          |  seq N+2
  +---------------+-------------------------+
```

Three rules run the entire protocol:
- **Per-message sequencing:** `next_expected = header_seq + msg_count` (one add + one compare detects any gap).
- **Heartbeat (`Count = 0`):** Sent every ~1 s with `next_expected`, distinguishing a quiet market from total packet loss.
- **End of Session (`Count = 0xFFFF`):** Replaces heartbeats at close; final trigger to re-request missed sequences.

**SoupBinTCP** carries OUCH and snapshot recovery over TCP with a 3-byte header: `PacketLength` (2 B) + `PacketType` (1 B: `L` login, `A`/`J` accept/reject, `S` sequenced server→client, `U` unsequenced client→server, `H` 1 s bidirectional heartbeat, `Z` end, `O` logout, `+` debug). **Sequence numbers are implied, never sent on the wire**—both sides increment per `S` packet from the login baseline, enabling offset replay at zero wire cost.

### 3.2 Nasdaq ITCH 5.0: Wire Layout, Fixed-Point & Book Trace

ITCH 5.0 (product name, not an acronym) obeys four wire rules:
- **Big-endian unsigned integers** throughout.
- **Fixed-width ASCII Alpha**, left-justified and right space-padded (`AAPL    ` = `41 41 50 4C 20 20 20 20` → one 64-bit load and compare, zero string allocations).
- **Fixed-point integer prices (`Price(4)`):** `dollars = raw_int ÷ 10,000`, capped at `200,000.0000` (`0x77359400`). **Never use IEEE-754 floats**—binary floating point cannot represent `0.01` exactly and breaks exact equality/order comparisons.
- **6-byte timestamp:** nanoseconds since midnight (max 281.47T ns > 86.4T ns/day), saving 2 B/message at the cost of a 6-byte load.

Every book message places a 2-byte **Stock Locate** at offset 1—a daily 1-based integer announced in `Stock Directory (R)`. Instead of hashing 8-byte symbols, dispatch is `books[locate]` (one bounds check, one load), and FPGA or kernel-bypass filters can shard instruments at offset 1 without decoding payloads.

| Type | B | Message | Book Effect |
|---|---|---|---|
| `S`/`R`/`H` | 12–39 | Sys/Dir/Halt | Session, locate map, halt |
| `A` / `F` | 36/40 | Add / +MPID | Insert resting order |
| `E` / `C` | 31/36 | Exec / +Px | Decrement qty; print trade |
| `X` / `D` | 23/19 | Cancel / Del | Decrement qty / remove |
| `U` | 35 | Replace | Remove old ref, add new |
| `P`/`Q`/`B` | 44–19 | Trade/X/Brk | Volume/VWAP only; no book |
| `I` | 50 | NOII | Auction imbalance state |

(`MPID` = 4-char Market Participant Identifier; `NOII` = Net Order Imbalance Indicator published before open/close crosses.)

**Byte-by-byte decode of a 36-byte `Add Order ('A')`:**

```text
  Off Len Field           Hex Bytes          Decoded
  --- --- --------------- ------------------ -------------
    0   1 Msg Type        41                 'A'
    1   2 Stock Locate    04 D2              1234
    3   2 Tracking Num    00 00              0
    5   6 Timestamp       1F 1A CE D9 F0 00  09:30:00.000
   11   8 Order Ref       00..00 00 2A       42
   19   1 Buy/Sell        42                 'B' (Buy)
   20   4 Shares          00 00 00 64        100
   24   8 Stock           41 41 50 4C 20..20 "AAPL    "
   32   4 Price(4)        00 23 CA 80        $234.5600
```

Verify the math: `0x1F1ACED9F000 = 34,200,000,000,000 ns = 34,200 s = 09:30:00`; `0x0023CA80 = 2,345,600 ÷ 10,000 = $234.5600`. On x86-64, decoding via `memcpy` + byte-swap compiles to ~6 L1-cache loads and 4 `bswap` instructions (**~10–15 CPU cycles, ~3–5 ns**). Avoid raw `reinterpret_cast` on unaligned wire offsets (undefined behavior in C++): `memcpy` into locals emits identical single-instruction unaligned `mov` loads cleanly.

**Worked 6-message trace for locate 1234 (`AAPL`):**

```text
  #1 A ref=42 B 100 @ 234.56 | B: .56x100  A: (empty)
  #2 A ref=43 B 200 @ 234.55 | B: .56x100, .55x200
  #3 A ref=44 S 150 @ 234.59 | B: .56/.55  A: .59x150
  #4 X ref=42 cancel=40      | ref 42 -> 60 sh (deduct)
  #5 E ref=42 exec=60        | ref 42 -> 0 sh  (delete)
     -> Best Bid drops to 234.55x200 (#43)
  #6 U orig=43 new=45 200@.57| carry side/sym from #43
     -> Best Bid 234.57x200 (#45), Ask 234.59 (2c spread)
```

Notice why the `order_ref → (locate, side, price, shares, level_ptr)` flat hash map is essential (built in [Ch 03](03-limit-order-book-and-matching-engine.md)): `X`, `E`, and `U` omit side, symbol, and original price. Drop `#1` and `#4` references a ghost. Three strict ITCH rules: (1) `X` Cancel is a cumulative **decrement**, never a set; (2) `U` Replace carries forward side/symbol from the old order; (3) `P`/`Q` non-displayed/cross prints update volume/VWAP only and **never** mutate the resting book.

### 3.3 Nasdaq OUCH 5.0: Order Entry, Idempotency & Risk Controls

OUCH 5.0 (rev 1.05) trades flexibility for raw speed. `Enter Order ('O')` packs an entire order into **47 fixed bytes**: `Type(1)`, `UserRefNum(4)`, `Side(1: B/S/T/E)`, `Qty(4)`, `Symbol(8)`, `Price(8, 4-dec)`, `TimeInForce(1: Day/IOC/GTX/GTT/After)`, `Display(1)`, `Capacity(1)`, `ISO(1)` (Intermarket Sweep Order), `CrossType(1)`, `ClOrdID(14)`, and `AppendageLen(2)`.

Rarely used fields live after offset 47 in a Tag-Length-Value (TLV) **Optional Appendage** (Tag 3 `MinQty`, Tag 5 `MaxFloor`, Tag 12 `PostOnly`, Tag 15 `ExpireTime`, `UserRefIdx`, `GroupID`, `SharesLocated`). Hot fields stay at compile-time offsets; unused optional tags cost zero bytes.

**Two protocol primitives worth stealing for any system:**
- **O(1) monotonic idempotency:** `UserRefNum` is strictly increasing per port (or per `UserRefIdx` channel). On reconnect, you can blindly resend in-flight orders—Nasdaq silently ignores any `UserRefNum ≤ last_processed`, remembering only *one* integer per port.
- **In-protocol kill switches:** `Mass Cancel (C)`, `Disable/Enable Order Entry (D/E)`, and cancel-on-disconnect live in the wire protocol because a runaway application cannot be trusted to stop itself.

**Order round-trip & cross-protocol reconciliation:**

```text
  Your Strategy                       Nasdaq Matching
    | O Enter Order (47B+TLV)               |
    +-------------------------------------->| risk + book
    | A Accepted (64B+, OrderRef + State)   |
    |<--------------------------------------+
    |          ... ITCH broadcasts 'A' ...  |
    | E Executed (36B+, qty, px, MatchNum)  |
    |<--------------------------------------+
```

`MatchNumber` is the foreign key joining private OUCH `E` fills to public ITCH `E` executions and `B` Broken Trades. Always trust the `Accepted` echo over your request (Nasdaq may re-price equal/better or shorten Time-In-Force), and treat `OrderState = 'D'` as **born dead** (accepted and immediately cancelled; no Cancel follows—waiting for one leaks order slots).

### 3.4 Simple Binary Encoding (SBE), CME MDP 3.0 & iLink 3

Maintaining 20 bespoke hand-rolled binary decoders does not scale, while **FIX Adapted for STreaming (FAST)**—the older stateful bit-packed compression standard—became CPU-bound as bandwidth stopped being scarce and CPU cycles took over. **Simple Binary Encoding (SBE)** (FIX Trading Community 1.0 standard; Real Logic `simple-binary-encoding` 1.40.x generating C/C++/Java/Rust/Go/C#) solves both: XML schemas generate zero-copy **flyweight** decoders (`wrap(buf, off)`).

```text
  +----------------------------------------------------+
  | MESSAGE HEADER (8B fixed, little-endian default)   |
  | blockLength(u16)|templateId(u16)|schemaId|version  |
  +----------------------------------------------------+
  | ROOT BLOCK (blockLength bytes; compile-time offset)|
  | field_addr = msg_start + 8 + field_offset          |
  +----------------------------------------------------+
  | REPEATING GROUPS (optional, nestable)              |
  | dim hdr: blockLength + count -> count * blockLen   |
  +----------------------------------------------------+
  | VAR-LENGTH DATA (optional: length prefix + bytes)  |
  +----------------------------------------------------+
```

- **Native little-endian:** Matches x86-64 and ARM, deleting `bswap` on every integer field.
- **Append-only schema evolution:** New fields may only append to the root block. An older v1 decoder reading a v2 message jumps forward using the message's own `blockLength`:

```text
  v1 decoder (knows 28B) reading a v2 msg (blockLen=36):
  +--------+---------------------+---------+------------+
  | Hdr 8B | v1 fields (0..27)   | v2(8B)  | Groups ... |
  +--------+---------------------+---------+------------+
           |<--- read 0..27 --->|  SKIP ->| lands exact!
```

  In reverse, a v2 decoder reading v1 checks header `version` and returns a type-specific **null sentinel** (no presence bitmap needed).

**CME Group** runs SBE across both stacks: **MDP 3.0** wraps SBE messages inside a 12-byte UDP multicast packet header (`4B MsgSeqNum + 8B SendingTime ns`) on A/B channels (publishing both MBO and MBP), while **iLink 3** carries SBE order entry over the FIXP binary session protocol.

| Format | Field Access | Evolves? | Latency Fit |
|---|---|---|---|
| JSON / FIX | Scan + parse | Yes | Too slow |
| Protobuf | Tag walk + varint | Yes | Variable offsets |
| FlatBuf/Cap'nP | Vtable / ptr load | Yes | Extra indirection |
| FAST | Bit-unpack + state | Hard | CPU-bound |
| SBE / ITCH | `base + const` | Append/TLV | Sub-10 ns decode |

### 3.5 A/B Multicast Arbitration, Gaps & Snapshot Sync

Recovering from UDP multicast loss uses three escalating tiers:

```text
  Tier 1: A/B ARBITRATION (us, always live, 2x NIC RX)
    Feed A & B (disjoint paths, identical sequences)
    seq == next -> deliver, next = seq + count
    seq <  next -> drop duplicate
    seq >  next -> buffer + start gap timer (~0.2-2 ms)
                           |
                           v (timer fires)
  Tier 2: MOLDUDP64 RE-REQUEST (single-digit ms)
    Unicast 20B (Session, Seq, Count) -> replay server
    Reply arrives as normal MoldUDP64 on same socket
                           |
                           v (gap too large)
  Tier 3: SNAPSHOT + REPLAY SYNC (100s of ms)
    Drop book -> pull Nasdaq GLIMPSE (SoupBinTCP) or
    CME continuous UDP snapshot carousel -> get snap_seq
    Discard buffered live <= snap_seq; replay > snap_seq
```

Line A vs B is **not failover**—there is no leader election or timeout; stateless per-packet deduplication absorbs single-path switch drops inline. Feed handlers publish per-instrument states (`SYNCED`, `GAP`, `RECOVERING`, `STALE`). **Never apply unsequenced updates, and never let a strategy trade on a non-`SYNCED` book.**

---

## 4. In Production & Live Inspection

A production feed handler pins one busy-polling thread per feed to an isolated CPU core (see [OS Fundamentals Ch 20](../os-fundamentals/06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md)) using kernel bypass (`AF_XDP`, `DPDK`, `OpenOnload`/`ef_vi`; [OS Fundamentals Ch 15](../os-fundamentals/04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md)) with hardware NIC RX timestamps ([Ch 04](04-clock-sync-white-rabbit-and-hw-timestamping.md)):

```text
  [NIC Bypass + HW TS] -> [A/B Arbitrator] -> [Decoder]
                                                  |
  [Slow Conflator] <--(state only)-- [Book Builder]
  (UI/risk/DB)                            | (SPSC ring)
                                   [Hot Strategy]
```

**Hot-path engineering rules:**
- **Skewed dispatch:** A dense `switch` ordered by hot message frequency (`A`, `D`, `X`, `E`, `U`) usually beats a 256-entry indirect function-pointer table because branch predictors learn skew better than indirect jumps ([Ch 05](05-mechanical-sympathy-and-branchless-cpp.md)).
- **Cache-line layout:** Fit each order struct inside one 64-byte cache line ([OS Fundamentals Ch 02](../os-fundamentals/01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)); store active price levels in a flat tick-indexed array `(price - base) ÷ tick` around the touch, with a fallback tree far from market.
- **Zero-alloc Java & C++:** C++ uses pre-allocated arenas; Java pairs Real Logic SBE + Aeron off-heap Agrona `DirectBuffer` or JDK 22–25 `java.lang.foreign.MemorySegment` with pre-open JIT warmup to avoid mid-session deoptimization ([Ch 06](06-low-latency-java-aeron-chronicle-disruptor.md)).
- **Safe conflation:** Slow downstream screens/DBs read overwrite-in-place slots per locate. Conflate **state** (top-of-book), **never events** (trade prints).

**Safe zero-copy ITCH `Add Order` decode in C++ (no UB, compiles to `mov` + `bswap`):**

```cpp
inline uint32_t read_be32(const uint8_t* p) {
  uint32_t v;
  std::memcpy(&v, p, sizeof(v));
  return __builtin_bswap32(v);
}
inline uint64_t read_be64(const uint8_t* p) {
  uint64_t v;
  std::memcpy(&v, p, sizeof(v));
  return __builtin_bswap64(v);
}
// ITCH 'A' (36B): locate@1, ref@11, qty@20, px@32
uint64_t ref = read_be64(buf + 11);
uint32_t qty = read_be32(buf + 20);
uint32_t px4 = read_be32(buf + 32); // $ = px4 / 10000
```

**Production verification & live inspection commands:**

```bash
# Capture raw multicast A+B with HW timestamps to pcap
tcpdump -i eth2 -j adapter_unsynced -s 0 -w feedA.pcap \
  'udp and (dst net 233.54.12.0/24)'

# Verify zero-branch bswap lowering on decode function
objdump -d -M intel ./feed_handler | grep -A 25 read_be

# Deterministic replay: diff book against reference
./feed_replay --pcap feedA.pcap --ref-book expected.bin
```

**Modern protocol evolution (OPRA 6.4a):** Beyond sharding across 96 multicast lines with dynamic symbol-to-channel rebalances, OPRA's 21-byte block header now carries a **Session Indicator** (`0x00` regular hours vs `0x01–0x05` Global Trading Hours weekday trade dates across midnight), an explicit **retransmission flag**, and a **2-byte block checksum** above UDP.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Failure Mode | Root Cause | Fix / Defense |
|---|---|---|
| Silent book drift | `X` as set; mutating book on `P`/`Q` | Decrement on `X`; ignore `P`/`Q` in book |
| Order slot leak | Ignored OUCH `State='D'` born-dead | Immediately close slot on `State='D'` |
| 2× L1 cache miss | Order struct > 64 B or misaligned | Pack to ≤ 64 B; align to cache line |
| Corrupted VWAP | Conflated trade events | Conflate state only, never events |
| Overnight bug | Clock-derived trade date in GTH | Read protocol Session Indicator byte |
| Rebalance drops | Hardcoded OPRA channel map | Load symbol-to-channel map dynamically |

**When NOT to over-optimize:**
- **Keep FIX tag=value** for institutional order routing, drop copies, allocations, compliance, and post-trade—where human debuggability at 2 AM beats saving 20 µs.
- **Skip MBO** if your strategy never rests passive orders; MBP or SIP costs 5–20× less bandwidth and memory.
- **Use SBE over bespoke binary** whenever you integrate multiple venues or internal microservices; hand-rolled structs only pay off when one exchange mandates them (ITCH/OUCH).
- **Do not chase 1-msg/pkt on 1 GbE links:** unshaped microbursts drop packets; upgrade the link (10G/25G/40G) or accept modest packet coalescing.

---

## 6. 60-Second Cheat Sheet

- **Decode = offset arithmetic:** Binary protocols place fields at fixed offsets (`base + const`) so decoding takes ~10–15 cycles (`mov` + `bswap`), zero branches, and zero heap allocations.
- **Two mirror stacks:** Outbound market data uses lossy UDP multicast (ITCH/MoldUDP64, CME MDP 3.0/SBE) for fair fan-out; inbound order entry uses reliable TCP (OUCH/SoupBinTCP, CME iLink 3/FIXP).
- **Fixed-point integers always:** ITCH `Price(4)` divides raw integers by 10,000; never use IEEE-754 floats for prices. Use 2-byte `Stock Locate` as an O(1) `books[locate]` array index.
- **Three ITCH invariants:** `X` Cancel decrements cumulatively; `U` Replace inherits side/symbol from your order map; `P`/`Q` hidden/cross prints never touch the resting book.
- **OUCH reliability primitives:** Monotonic `UserRefNum` gives O(1) exchange-side idempotency; TLV appendages evolve schemas without shifting offsets; `OrderState='D'` means born dead; kill switches live in the protocol.
- **SBE beats Protobuf & FAST:** Append-only root blocks + `blockLength` skip give safe v1↔v2 evolution at constant offsets, native little-endian kills `bswap`, and null sentinels replace presence bitmaps.
- **3-tier multicast recovery:** Always-live A/B arbitration (stateless dedup) → unicast re-request → TCP/carousel snapshot + buffered replay. Never trade on a `GAP` or `RECOVERING` book.
- **Build for deterministic replay:** Capture raw `pcap`, ban wall-clock time and nondeterministic iteration from the hot path, and replay full trading days byte-for-byte.

---

**Previous:** [01. FPGA Trading Pipelines](01-fpga-trading-pipelines.md) | **Index:** [HFT & Low-Latency](README.md) | **Next:** [03. Limit Order Book & Matching Engine](03-limit-order-book-and-matching-engine.md)
