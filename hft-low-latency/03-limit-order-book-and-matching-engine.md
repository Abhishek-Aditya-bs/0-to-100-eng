[← HFT & Low-Latency Index](README.md) · Chapter 03 of 06

# 03. Limit Order Book & Matching Engine

> **A matching engine is a provable fairness machine first and a fast program second.** The fastest venues on Earth do not parallelize a book across threads; they run a *single-threaded*, allocation-free, event-sourced deterministic state machine where one cache-hot core beats lock-heavy thread pools by orders of magnitude.

---

## 1. The Engineering Problem

When two strangers trade on an exchange, neither verifies the other exists. The venue's product is a legally binding guarantee: *your order was processed by published rules, in arrival order, at the best available price*. In the US this is enforced under Regulation National Market System (Reg NMS), and in Europe under Markets in Financial Instruments Directive II (MiFID II). Reordering orders under load is not a performance glitch—it is a regulatory violation.

Order flow is simultaneously adversarial and violently bursty. High-Frequency Trading (HFT) firms cancel and replace quotes on every tick of a correlated instrument, while central-bank announcements or index rebalances multiply message rates across thousands of symbols inside one millisecond. On major equity and futures venues, **90%+ of messages are adds and cancels** (order-to-trade ratios above 10:1)—making the *cancel* path, not the trade path, the dominant hot loop.

Standard backend architectures break on every axis at once:

| Naive Design | Why It Fails |
|---|---|
| SQL + `SELECT ... FOR UPDATE` | ms latency; WAL fsync floor; lock-queue reorders |
| Thread pool + `ConcurrentHashMap` | Lock arbitration breaks arrival order (unfair) |
| Microservices + Kafka per hop | 10–100 µs/hop exceeds the entire match budget |
| Per-message heap allocation | Garbage Collection (GC) / `malloc` stalls market |

A major venue must sustain millions of inbound messages per second across symbol partitions at peak, acknowledge orders in tens of microseconds wire-to-wire (hundreds of nanoseconds to a few microseconds inside the match loop), keep p99.9 tight to the median, and reproduce any trade byte-for-byte months later during regulatory audit.

---

## 2. The Mental Model in One Picture

```text
  +----------------------------------------------------+
  | MEMBERS (HFT / Brokers / Market Makers)            |
  +-------------------------+--------------------------+
                            | Sessions + pre-trade risk
  +-------------------------v--------------------------+
  | ORDER GATEWAYS (auth, credit/collar checks)        |
  +-------------------------+--------------------------+
                            | Validated commands
  +-------------------------v--------------------------+
  | SEQUENCER (Raft-replicated append-only journal)    |
  | Stamps ONE global seq# + HW timestamp per event    |
  +------------+-----------------------------+---------+
               | Sequenced stream            |
               v                             v
  +-------------------------+   +----------------------+
  | PRIMARY MATCHING ENGINE |   | FOLLOWER REPLICA     |
  | (1 thread / partition)  |   | (outputs suppressed) |
  | Pure fold on LOB state  |<==| State checksum diff  |
  +------+-----------+------+   +----------------------+
         |           |
         v           v          (T+90d audit / CI diff:
   Private acks  Public feed     replay journal ->
   & fills       (ITCH-style     byte-identical trades)
   (OUCH-style)  multicast)
```

**"Who came first" is fixed at the sequencer, not inside the engine.** Once every event carries a sequence number and timestamp, the matching engine becomes a pure deterministic fold: `(book_state, event) → (new_state, fills, book_deltas)`. Outputs split into private per-member acknowledgments and fills (OUCH-style, see [Ch 02](02-market-data-protocols-itch-ouch-sbe.md)) and anonymized public market-data deltas (ITCH-style). It is the exact Kafka partition contract—total order inside a partition, replayable consumers—where the fold function moves money.

---

## 3. How It Actually Works

### 3.1 Price-Time Priority, Tick Size & Pro-Rata Allocation

Every continuous **Limit Order Book (LOB)** enforces two rules: **price priority** (a better-priced resting order always fills before a worse one; an engine never trades through a better quote on its own book) and **time priority**—First-In, First-Out (FIFO) within a price level—which rewards whoever committed capital earliest and drives tight spreads.

```text
  ASK side (resting sells; best = lowest price)
  +--------+-----+-------------------------------+
  | 100.04 | 300 | [C:300]                       |
  | 100.03 | 200 | [B:200]  <- best ask          |
  +--------+-----+-------------------------------+
  |   spread = 100.03 - 100.01 = 0.02            |
  +--------+-----+-------------------------------+
  | 100.01 | 100 | [A:100]  <- best bid          |
  | 100.00 | 250 | [D:250]                       |
  +--------+-----+-------------------------------+
  BID side (resting buys; best = highest price)
```

The best bid and best ask form the **Best Bid and Offer (BBO)**; the cross-venue US aggregate computed by the Securities Information Processor (SIP) is the **National Best Bid and Offer (NBBO)**. (Keep straight a naming collision: feed vendors call BBO "L1" and depth "L2/L3", unrelated to CPU L1/L2/L3 caches.)

The **tick size**—minimum price increment (e.g., $0.01 above $1.00 under SEC Rule 612, SEC's 2024 half-penny tick-size amendments for tick-constrained names, and MiFID II Article 49 liquidity bands)—governs queue depth. Halving the tick doubles price levels and halves queue depth: a *data-structure* consequence of a *regulatory* dial. At any level, queue position determines fill quality:

```text
  queue_ahead(o) = Σ q_j   (all earlier orders j at p)
```

Two orders at the same price are not equal: position 1 fills on routine benign flow, while position 40 fills mostly when everyone ahead gets run over right before the price moves against it. Shrinking this **adverse selection** is why firms invest in Field-Programmable Gate Array (FPGA) pipelines ([Ch 01](01-fpga-trading-pipelines.md)) and kernel-bypass networking ([OS Ch 19](../os-fundamentals/06-low-latency-labs-and-drills/19-hft-networking-wire-to-trade.md)).

**Beyond FIFO: Pro-Rata & Hybrids.** In slow-moving products (short-term interest-rate futures, many options), pure FIFO degenerates into a hardware speed race. Venues instead use **pro-rata** allocation proportional to resting size:

```text
  alloc_i = ⌊Q_agg × q_i ÷ Q_level⌋
```

Worked rounding example: level 100.00 rests `[P:400, Q:150, R:50]` (`Q_level = 600`), and an aggressor sells `100`:
- `P`: `⌊100 × 400 ÷ 600⌋ = ⌊66.67⌋ = 66`
- `Q`: `⌊100 × 150 ÷ 600⌋ = ⌊25.00⌋ = 25`
- `R`: `⌊100 ×  50 ÷ 600⌋ = ⌊ 8.33⌋ =  8`

The sum is `99`, leaving 1 lot resolved by a published remainder rule (typically FIFO or largest-first) plus a minimum-allocation threshold to prevent dust fills. Pro-rata encourages **over-quoting** (posting excess size expecting partial fills), so venues tune hybrids:

| Algorithm | Rewards | Typical Venues / Products |
|---|---|---|
| FIFO (price-time) | Speed, initiative | Equities, liquid futures |
| Pro-rata | Resting size | Rate futures, options |
| FIFO + TOP carve-out | Initiative → size | CME hybrid futures |
| Parity (NYSE) | DMM / floor share | NYSE-listed equities |

CME's **TOP order** carve-out grants capped FIFO priority to the order that improved the price before pro-rata splits the rest, while NYSE's **parity** model lets Designated Market Makers (DMMs) and floor brokers share fills on parity with time-priority quotes.

### 3.2 Book Data Structures & Cache-Resident Layout

Every book structure is a bet on the CPU cache hierarchy ([OS Ch 02](../os-fundamentals/01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)): L1 hit ≈ 1 ns, L2 ≈ 3–4 ns, L3 ≈ 10–15 ns, DRAM miss ≈ 60–100 ns. One cold pointer chase costs ≈ 100 arithmetic instructions, so `O(log P)` pointer chasing across heap-allocated `std::map` or Java `TreeMap` nodes loses badly to flat arrays.

Tuned engines exploit domain structure—prices sit on a bounded integer tick grid clustered near the BBO—using a **dense price ladder + occupancy bitmap + intrusive FIFO lists + preallocated order pool + open-addressed ID hash**:

```text
  i = (p - p_0) ÷ tick     (int64 ticks; zero floats)

  idx     0     1     2      3      4     5
       +-----+-----+------+------+-----+------+
  arr  |99.98|99.99|100.00|100.01|100.02|100.03| ...
       |  -  |  -  | 250  | 100  |  -   | 200  |
       +-----+-----+--+---+--+---+------+--+---+
                      |      |             |
  intrusive FIFO      v      v             v
  (in order pool)  [D:250] [A:100]      [B:200]

  bitmap:  0  0  1  1  0  1 ...
  best level = single tzcnt / lzcnt instruction (O(1))
```

Covering ±5,000 ticks at ~16 B per level header takes ~160 KB—fitting inside one core's L2 cache, with active BBO lines pinned in L1. Rare far-away prices spill into an overflow map, and the ladder re-anchors when the market drifts. Best bid/ask lookup becomes a branchless hardware find-first-set (`tzcnt`/`lzcnt` on x86, see [Ch 05](05-mechanical-sympathy-and-branchless-cpp.md)).

Two companions complete `O(1)` add, `O(1)` cancel, `O(1)` fill, `O(1)` BBO, and `O(levels)` depth walks with zero allocation:
- **Open-addressed Order-ID hash map** (linear probing, primitive keys—never boxed `HashMap<Long, Order>`): maps `order_id → pool_idx` in `O(1)` for the 90%+ cancel workload.
- **Preallocated order pool + intrusive links**: all order structs live in one contiguous startup array managed via a free-list, with a per-slot **generation counter** bumped on reuse to catch stale IDs. Because `prev`/`next` pointers live *inside* the order struct, unlinking a cancelled order is pointer surgery on already-hot cache lines.

```text
  Cancel(order_id=9042) -> O(1), zero heap alloc:

  [ID Hash (flat array)]    [Preallocated Order Pool]
  +---------------+         +-------------------------+
  | 9042 -> slot7 |-------->| slot7 (gen=3, qty=200)  |
  +---------------+         |  level_idx = 5 (100.03) |
                            |  prev -> slot2          |
                            |  next -> slot9          |
                            +-------------------------+
  Unlink: slot2.next = slot9; slot9.prev = slot2;
          slot7.gen++; push slot7 to free_list
```

| Structure | Best / Update | Cache | Verdict |
|---|---|---|---|
| RB-tree (`std::map`) | `O(log P)` / `O(log P)` | Pointer chase | Backtests only |
| Sorted array | `O(1)` / `O(P)` move | Linear, good | Tiny books |
| Dense ladder + bitmap | `O(1)` ffs / `O(1)` | Hot in L1/L2 | **Standard** |
| Price hash / skip list | `O(P)` / `O(log P)` | Mixed / poor | Avoid alone |

### 3.3 The Matching Loop, Worked Trace & Order Types

An incoming order sweeps opposite levels while its limit crosses the best resting price, filling at the **maker's** price (giving price improvement to the aggressor) strictly FIFO head-first:

```text
on NEW_ORDER(o):
  opp = book.asks if o.side == BUY else book.bids
  while o.qty > 0 and opp.not_empty():
    best = opp.best_level()          # O(1) bitmap ffs
    if not crosses(o.limit, best.price): break
    maker = best.queue.head          # FIFO head
    if stp_match(o, maker): handle_stp(o, maker); continue
    fill = min(o.qty, maker.qty)
    execute(best.price, fill, maker, o)  # maker's price
    maker.qty -= fill; o.qty -= fill
    if maker.qty == 0:
      best.queue.pop_head()          # O(1) intrusive
      if best.queue.empty(): opp.clear_bit(best)
  if o.qty > 0:
    if o.tif in (IOC, FOK): cancel_remainder(o)
    else: rest(o)                    # tail of own level
```

**Worked 5-event trace** (XYZ, tick `0.01`, starting from the §3.1 book: `ASK 100.04 [C:300], 100.03 [B:200] | BID 100.01 [A:100], 100.00 [D:250]`):

1. **E: BUY 150 @ 100.02 (Day).** Does not cross `100.03`. Rests as new best bid; spread tightens `0.02 → 0.01`.
2. **F: SELL 400 @ 100.01.** Crosses bids `≥ 100.01`: fills E (`150 @ 100.02`), fills A (`100 @ 100.01`), stops at `100.00`, and rests `150` as new best ask `@ 100.01` (book flips through the old spread). Blended sale price:
   ```text
   avg = (150 × 100.02 + 100 × 100.01) ÷ 250
       = 25,004.00 ÷ 250 = 100.016   (beats 100.01 limit)
   ```
3. **H: BUY 100 @ 100.00.** Does not cross `100.01`; joins tail behind D: `[D:250, H:100]`.
4. **G: BUY 200 @ 100.03, Immediate-or-Cancel (IOC).** Fills F (`150 @ 100.01`), then partially fills B (`50 @ 100.03`), leaving `B:150`.
5. **Cancel B.** `O(1)` ID hash → intrusive unlink → clear `100.03` bit. Final book: `ASK 100.04 [C:300] | BID 100.00 [D:250, H:100]`. Spread widened `0.02 → 0.01 → 0.04` (**market impact**).

**Fill-or-Kill (FOK) subtlety:** An all-or-nothing FOK order *cannot* run the loop directly—you must pre-scan crossable depth first, then either execute atomically or cancel having mutated zero book state. Partial FOK execution is a classic matching bug.

**Order types, Time-in-Force (TIF), guard rails & STP.** Almost all exchange order types desugar into parameters on this same loop:

| Order Type / TIF | Engine Behavior |
|---|---|
| Limit / Day / GTC | Base loop; expires at close (Day) or on cancel |
| Market | Limit capped at collar / LULD protection bound |
| IOC / FOK | Never rests; FOK requires full-qty pre-scan |
| Post-Only | Reject/reprice if crossing (earns maker rebate) |
| Iceberg / Reserve | Displays slice; refresh rejoins *back* of FIFO |
| Stop / Pegged | Parked until trigger prints / repriced on BBO |
| MOO / MOC | Held for opening/closing single-price call cross |

Two vital safety rules sit right on this loop:
- **Price protection & auctions:** Market orders carry per-order collar bands and, in US equities, **Limit Up-Limit Down (LULD)** rolling reference bands that bound or halt runaway sweeps. At market open and close, continuous FIFO pauses for **call auctions** that compute one clearing price maximizing executable volume (the closing cross is the largest liquidity event of the equity day).
- **Self-Trade Prevention (STP):** Prevents illegal wash trades when two strategies at one firm cross. A single branch at `maker = best.queue.head` compares participant STP keys at near-zero latency cost:

| STP Mode | Engine Action on Self-Cross |
|---|---|
| Cancel Newest | Kill incoming aggressor; book untouched |
| Cancel Oldest | Kill resting maker; aggressor continues |
| Cancel Both | Kill both orders outright |
| Decrement & Cancel | Kill smaller; shrink larger by its qty |

### 3.4 Single-Threaded Engine, LMAX Disruptor & Determinism

Because event `N+1` depends on the book state left by event `N`, matching one symbol is an **inherently serial dependency chain**. Adding locks adds zero parallelism, destroys private cache residency, introduces lock-convoy jitter, and creates nondeterministic interleavings.

LMAX proved this on commodity dual-socket Nehalem hardware with its single-threaded **Business Logic Processor (BLP)**: naive sequential Java ran ~10k orders/s, Just-In-Time (JIT)-friendly refactoring hit ~100k, and cache-aware custom collections reached **6 million orders/s** on one thread—a 600× gain without adding threads. To feed the BLP without `ArrayBlockingQueue` contention, LMAX built the **Disruptor**, a preallocated single-writer ring buffer coordinated by sequence barriers (mean handoff ~52 ns vs ~32,757 ns for `ArrayBlockingQueue`; p99 128 ns vs ~2.1 ms; Disruptor 4.x exceeds 160M ops/s single-producer on modern AMD EPYC CPUs; see [Ch 06](06-low-latency-java-aeron-chronicle-disruptor.md)):

```text
  network -> [ Input Disruptor Ring (preallocated) ]
              |- journal to disk  -+
              |- replicate to DR   +-> barrier (all 3)
              |- unmarshal bytes  -+
                                   |
                                   v
              [ Business Logic Processor (1 thread) ]
              (entire book in RAM, zero alloc/locks)
                                   |
                                   v
             [ Output Disruptor Ring ]
              |- marshal -> private acks  -> members
              |- marshal -> public deltas -> ITCH feed
```

**Scaling beyond one core:** Partition symbols across independent matching instances (Nasdaq INET shards the US symbol range this way), each with its own sequencer stream, journal, and replicas. Concurrency lives at the edges (I/O, journaling, Raft-based sequencer replication such as Aeron Cluster), never inside the match loop.

**Determinism & failover invariants.** Treating the book as `fold(match, empty_book, journal)` yields sub-minute crash recovery (load snapshot + replay journal tail), hot active-passive failover (2–3 replicas running identical state, verified via periodic **state checksums** before releasing a follower's outputs), byte-exact regulatory audit, and production-replay CI diffs. To keep replays bit-exact forever, the matching core bans six hazards:

| Banned Hazard | Why It Breaks Replay | Deterministic Fix |
|---|---|---|
| Wall-clock reads | Time differs on replay | Stamp time on input event |
| Floating-point math | Rounding / non-assoc. | Integer `int64` ticks only |
| Hash-map iteration | Layout-dependent order | Iterate arrays/lists only |
| Multi-threading | Interleaving reorders | One thread per partition |
| Unseeded RNG | Diverges per replica | Seed from event stream |
| Heap alloc / GC | Tail jitter / OOM | Preallocated startup pools |

Notice the first row: even "now" enters the engine as data stamped by the sequencer using hardware-disciplined clocks ([Ch 04](04-clock-sync-white-rabbit-and-hw-timestamping.md)).

---

## 4. In Production & Live Inspection

Regulated matching engines run on owned bare metal inside specific colocation facilities because microsecond queue races make physical proximity the product:

| Venue | Colocation Site | Matching Architecture |
|---|---|---|
| Nasdaq INET | Carteret, NJ | Symbol-partitioned; ITCH/OUCH |
| NYSE Pillar | Mahwah, NJ | Parity allocation with DMMs |
| Cboe Equities | Equinix NY5 (NJ) | Cable-equalized via NY4/NY6 |
| CME Globex | Aurora, IL | FIFO / pro-rata / TOP hybrid |
| IEX | NJ data centers | 350 µs optical-fiber speed bump |
| Eurex T7 | Frankfurt area | Partitioned T7 architecture |

A few operational realities calibrate expectations:
- **Speed bumps as fairness:** IEX routes inbound and outbound messages through a coiled **350 µs** optical-fiber delay so its own NBBO view updates before fast takers can pick off stale resting orders.
- **Latency budget breakdown:** The in-cache match loop itself takes ~hundreds of nanoseconds to a few microseconds; major venue wire-to-wire acks run ~tens of microseconds (some single-digit) because gateways, pre-trade risk, sequencing, and feed publication consume most of the budget. By contrast, cloud-hosted crypto venues operate at millisecond-class latency, and CME's latency-sensitive Globex match remains colo-adjacent alongside its 10-year Google cloud partnership (USD 1B investment, 2021).
- **Global adoption:** Nasdaq's ITCH feed model is used well beyond US equities, including Japan Exchange Group (JPX, which interposes load balancers ahead of gateways) and Singapore Exchange (SGX).

**Live inspection on Linux.** Verify your book stays cache-resident, compiles bitmap scans to single instructions, and replays deterministically across builds:

```bash
# 1. Measure cache & branch behavior on a replay benchmark
perf stat -e cycles,instructions,L1-dcache-load-misses,\
LLC-load-misses,branch-misses \
  ./lob_replay --journal day_capture.bin --pin-core 4

# 2. Confirm O(1) best-level compiles to tzcnt / lzcnt
objdump -d ./lob_replay | grep -E "tzcnt|lzcnt|bsf|bsr"

# 3. CI determinism gate: diff state checksums & outputs
./lob_replay --build v1 --journal prod.bin --hash > r1.txt
./lob_replay --build v2 --journal prod.bin --hash > r2.txt
diff -u r1.txt r2.txt   # non-empty = determinism bug!
```

On a well-tuned C++ ladder pinned to an isolated core ([OS Ch 20](../os-fundamentals/06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md)), expect single-digit nanoseconds per `tzcnt` BBO lookup, near-zero `LLC-load-misses` on the cancel hot path, and an identical SHA-256 / xxHash64 book checksum every `N` events between primary and follower.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Every alternative to a single-threaded, software-core matching engine hits a structural wall:

| Alternative | Fatal Flaw |
|---|---|
| Threads + locks | Serial chain: zero parallelism, fairness bug |
| DB in match path | ~1000× slower; keep DB in clearing/settlement |
| Kafka hop per stage | One broker RTT exceeds total match budget |
| GPU matching | Serial dependency chain + PCIe µs tax |
| Full-FPGA matching | Rulebook churn beats months-long RTL cycles |
| Public cloud match | Multi-tenant jitter breaks µs fairness SLAs |

Equilibrium in modern venues: **hardware (FPGA) at the edges** where logic is stable and parallel (feed handlers, pre-trade risk, gateway framing), and **deterministic software at the center** where order types, STP rules, halts, and auctions change on regulatory deadlines.

**Production gotchas & triage:**
- **Ladder window drift:** A sharp gap or news move can push price past `p₀ ± 5,000` ticks. Always handle out-of-window prices cleanly via an overflow tree and trigger window re-anchoring *only* on deterministic sequence-number boundaries so replicas stay bit-identical.
- **ABA bug on pooled order IDs:** Reusing a pool slot without incrementing its **generation counter** lets a delayed cancel silently delete a different trader's newer order.
- **Silent replica divergence:** A stray float or uninitialized padding byte can make a follower disagree with the primary only after a rare STP or FOK path. Emit and compare periodic deterministic book-state checksums continuously—never discover divergence during failover.

**When not to over-optimize:** For strategy backtesters, low-volume Request-for-Quote (RFQ) desks, or internal simulators below ~50k msgs/s, a clean `std::map` (or `TreeMap`) plus FIFO `deque` is simpler, unbounded in price range, and fast enough. Pay the complexity cost of dense tick ladders, intrusive pools, and isolated Disruptor cores only when sub-10 µs p99.9 or >100k msgs/s per book actually moves the needle.

---

## 6. 60-Second Cheat Sheet

- **Fairness first:** Price-time priority (FIFO) is a regulatory contract (Reg NMS / MiFID II); tick size sets the trade-off between speed races (coarse ticks, adverse selection) and price competition (fine ticks).
- **Design for cancels:** 90%+ of venue messages are adds/cancels. Use a dense tick-indexed array + `tzcnt`/`lzcnt` occupancy bitmap + intrusive FIFO lists + preallocated pooled nodes + open-addressed ID hash for `O(1)` add, cancel, and BBO in L1/L2 cache.
- **Core match invariants:** Always fill at the **maker's** price, head-of-queue first; pre-scan depth before mutating state for FOK; apply STP (cancel newest/oldest/both/decrement) as one key-compare branch at queue head; enforce collars, LULD bands, and open/close call auctions.
- **Allocation as incentives:** FIFO rewards speed; pro-rata (`⌊Q_agg × q_i ÷ Q_level⌋`) rewards resting size (inviting over-quoting); hybrids like CME TOP and NYSE parity blend initiative with size/DMM participation.
- **Single-threaded beats locks:** Matching one symbol is strictly serial. One cache-hot thread (LMAX BLP: 6M orders/s) fed by lock-free Disruptor rings scales horizontally by **symbol partitioning**, never per-book threading.
- **Determinism = recovery + failover + audit:** Sequencer fixes total order and time (Raft-replicated journal); engine bans wall clocks, floats, map iteration, threads, unseeded RNG, and allocation—verified live via replica state checksums.
- **Where latency actually goes:** The in-cache match loop is sub-µs to a few µs; wire-to-wire tens of µs are dominated by gateways, risk, sequencing, and feed fan-out—so venues put FPGAs at the edges and deterministic software at the core.

---

**Previous:** [02. Market Data Protocols: ITCH, OUCH & SBE](02-market-data-protocols-itch-ouch-sbe.md) | **Index:** [HFT & Low-Latency](README.md) | **Next:** [04. Clock Sync: White Rabbit & Hardware Timestamping](04-clock-sync-white-rabbit-and-hw-timestamping.md)
