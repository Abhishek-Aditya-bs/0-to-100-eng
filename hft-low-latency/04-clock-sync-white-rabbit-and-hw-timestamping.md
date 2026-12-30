[← HFT & Low-Latency Index](README.md) · Chapter 04 of 06

# 04. Clock Sync: White Rabbit & Hardware Timestamping

> **Tick-to-trade latency is a subtraction between two clocks.** At sub-microsecond High-Frequency Trading (HFT) speeds, a normal 5 µs clock skew is 10× larger than the signal—inverting causality and turning every latency optimization into noise. Making the ruler honest requires moving time distribution down to the optical physical layer.

---

## 1. The Engineering Problem

A competitive Field-Programmable Gate Array (FPGA) trading path runs in a few hundred nanoseconds wire-to-wire; a tuned software path runs in single-digit microseconds. Every tick-to-trade measurement computes `t_out - t_in` across separate devices—a capture tap, a market-data host, and an order gateway.

If Host A and Host B disagree by 5 µs (normal for Network Time Protocol (NTP) on a LAN), your measurement becomes `real_latency ± 5000 ns`. Worse, if Host B runs 5 µs ahead on an 800 ns path, the recorded order leaves *before* the tick arrived—the same causality inversion seen in skewed distributed traces or Kafka `LogAppendTime` logs, shrunk by six orders of magnitude.

Trading systems demand three distinct jobs from time, plus cross-venue attribution against exchange timestamps:

| Job | Question Answered | Logical Clocks? |
| :--- | :--- | :--- |
| Ordering | Did A happen before B? | Yes (Lamport/HLC) |
| Duration | How long from A to B? | **No** |
| Attestation | What UTC time was this? | **No** |

Logical clocks (Lamport counters, Hybrid Logical Clocks (HLC)) cannot measure nanoseconds or answer a regulator demanding Coordinated Universal Time (UTC). Only synchronized physical clocks solve all three.

At nanosecond scale, timing is mostly geometry:

| Medium | Propagation Speed | Delay / Metre |
| :--- | :--- | :--- |
| Vacuum / free space | `c = 2.998×10⁸ m/s` | `3.34 ns/m` |
| Single-mode fiber (`n≈1.47`) | `~2.04×10⁸ m/s` | `~4.9 ns/m` |
| Coax (`v = 0.66`) | `~1.98×10⁸ m/s` | `~5.0 ns/m` |
| FR4 PCB trace | `~1.50×10⁸ m/s` | `~6–7 ns/m` |

Light covers ~20 cm/ns in fiber. A 4 m cross-connect length mismatch adds ~20 ns of skew (why exchanges sell length-matched cross-connects). An uncompensated 30 m roof-antenna coax adds a permanent ~150 ns bias across the entire firm, and a Small Form-factor Pluggable (SFP) optical transceiver adds tens of nanoseconds of asymmetric TX vs RX delay.

Six terms govern every timing budget: **offset** (clock minus true time, ns), **frequency error** (rate error in parts per billion, `1 ppb = 1 ns/s`; `1 ppm = 1000 ppb`), **drift** (accumulated offset), **jitter/wander** (short/long-term random variation, bounded by Time Deviation (TDEV) and Maximum Time Interval Error (MTIE) masks such as ITU-T G.8272), **holdover** (accuracy after the reference dies), and **traceability** (auditable chain to UTC). A constant 200 ns offset cancels in subtraction; 500 ns of wander does not.

Free-running oscillators diverge fast. A plain ±100 ppm Ethernet crystal drifts `100 µs` in 1 s, `6 ms` in 60 s, and `360 ms` in 1 hour. A 1 ppb Oven-Controlled Crystal Oscillator (OCXO) drifts `~1 ns/s` (`3.6 µs/h`); a Rubidium atomic cell improves that by 2–3 orders of magnitude.

*(For Linux `TSC`, `vDSO`, `CLOCK_*`, and `chrony` internals, see [OS Fundamentals Ch 18](../os-fundamentals/05-isolation-time-and-tracing/18-time-clocks-tsc-vdso-and-ptp-tracing.md). This chapter focuses on sub-nanosecond hardware timing.)*

---

## 2. The Mental Model in One Picture

A trading firm builds a dedicated out-of-band **timing plane** alongside the **data plane** so every capture tap, Network Interface Card (NIC), and FPGA stamps packets with the exact same ruler:

```text
  === TIMING PLANE (dedicated out-of-band fiber) ===
   +---------------+
   | GNSS Antenna  | roof -> coax (~5 ns/m, MUST
   +-------+-------+ calibrate cable delay!)
           v
   +-------------------------------+
   | Grandmaster (GNSS + Rb cell)  |
   | Outputs: 1 PPS, 10 MHz, PTP   |
   +-------+-----------------------+
           | White Rabbit / PTP over dedicated fiber
   +-------v-----------------------+
   | Boundary Clocks (WR Switches) |
   +---+-----------+-----------+---+
       |           |           |
  === DATA PLANE ==|===========|====================
       v           v           v
   +-------+   +-------+   +-------+  every tap uses
   |L1 Tap |   |NIC PHC|   | FPGA  |  the SAME clock
   +---+---+   +---+---+   +---+---+
       |           |           |
  feed -> parse -> strategy -> order -> exchange
      t_A         t_B    t_C   t_D         t_E
```

Two orthogonal properties make this ruler work: **syntonization** (every clock ticks at the exact same *rate*, zero relative drift—like `System.nanoTime()`) and **synchronization** (every clock agrees on the *value/epoch*—like `System.currentTimeMillis()`). Rate without epoch cannot compare hosts; epoch without rate drifts between sync messages.

Here is the real-world accuracy ladder from WAN NTP to White Rabbit:

| Tier | Mechanism | UTC Accuracy |
| :--- | :--- | :--- |
| WAN / LAN `ntpd` | Software timestamps | `~1–10 ms` / `~234 µs` |
| LAN `chrony` | Better filter (+ HW ts) | `~35 µs` (`sub-µs` HW) |
| PTP (SW timestamps) | Kernel IEEE 1588 | `~1–10 µs` |
| PTP (HW, plain switch) | NIC PHC, no BC/TC | `~100 ns – 1 µs` |
| PTP (HW + BC/TC) | Timing-aware switches | `~50–500 ns` |
| White Rabbit | SyncE + PTP + DDMTD | **sub-nanosecond** |

```text
  Accuracy (log scale, better ->)
  10ms  1ms  100us  1us   100ns  1ns  100ps
   |     |     |     |      |     |     |
   *-----*-----*-----*      |     |     |
  WAN   LAN  chrony PTP     |     |     |
  NTP  ntpd  +HW ts SW      *-----|     |
                       PTP+HW+BC/TC     *-----*
               ^                        White Rabbit
   MiFID II RTS 25 (100us)        ^ HFT P&L lives here
```

Moving from kernel software timestamps to NIC PTP Hardware Clock (PHC) timestamps buys a 10–100× jump immediately; adding timing-aware Boundary Clocks (BC) and Transparent Clocks (TC) tightens it to hundreds of nanoseconds. Crossing below ~50 ns requires solving the physics that stops Precision Time Protocol (PTP, IEEE 1588).

---

## 3. How It Actually Works

### 3.1 Why Plain PTP Hits a Floor — and Asymmetry Math

Standard PTP uses a four-timestamp two-way packet exchange between Master and Slave (`Follow_Up` carries `t1` in two-step mode):

```text
     MASTER                             SLAVE
       |                                  |
    t1 +--- Sync -----------------------> + t2
       |                                  |
    t4 + <------------------ Delay_Req ---+ t3
       +--- Delay_Resp (carries t4) ----> +
```

Four timestamps yield two equations in offset `θ` and directional delays `d_ms`, `d_sm`:

```text
  t2 - t1 =  theta + d_ms     (master -> slave)
  t4 - t3 = -theta + d_sm     (slave -> master)

  Assuming d_ms = d_sm = d:
    d     = ((t2 - t1) + (t4 - t3)) / 2
    theta = ((t2 - t1) - (t4 - t3)) / 2
```

**The fatal assumption is `d_ms = d_sm`.** Every nanosecond of path asymmetry creates exactly **half a nanosecond** of permanent, invisible bias: `offset_error = (d_ms - d_sm) / 2`.

**Worked micro-example (120 ns fiber asymmetry):** Suppose duplex patch-panel routing adds 24 m to the return fiber (`24 m × ~5 ns/m = 120 ns`), so `d_ms = 1000 ns`, `d_sm = 1120 ns`, and the slave's true offset is `θ = 0 ns` (perfect):

```text
  t1 = 0,     t2 = 0 + 0 + 1000    = 1000
  t3 = 5000,  t4 = 5000 - 0 + 1120 = 6120

  d_est     = (1000 + 1120) / 2 = 1060 ns
  theta_est = (1000 - 1120) / 2 =  -60 ns

  Servo steps slave +60 ns to "correct" it:
    reported offset :   0 ns  (converged & green!)
    actual offset   : +60 ns  (permanently wrong)
```

Two hosts biased 60 ns in opposite directions sit 120 ns apart—a **34% error** on a 350 ns FPGA path that never averages out because it is bias, not variance.

Four independent asymmetry sources and two sub-floors cap plain PTP:

| Error Source | Magnitude | Mitigation |
| :--- | :--- | :--- |
| Unequal TX/RX fiber | `~5 ns/m` | Single-fiber WDM |
| SFP TX ≠ RX delay | `tens of ns` | Per-SFP calibration |
| PHY/SerDes bit-slip | `ns` (per link-up) | Phase measurement |
| Switch queueing | `µs` (burst-driven) | BC / TC switches |

* **Boundary Clock (BC)** terminates PTP on its uplink, disciplines its own clock, and re-originates PTP downstream. **Transparent Clock (TC)** adds its exact internal residence time into the PTP correction field so endpoints subtract queueing delay.
* **Sub-floors:** A 156.25 MHz NIC clock quantizes timestamps to `6.4 ns` ticks, and a 1 ppb OCXO sawtooths `1 ns/s` between 1 Hz PTP updates.

### 3.2 White Rabbit (IEEE 1588-2019 High Accuracy Profile)

Born at CERN for particle accelerators and standardized as the **IEEE 1588-2019 High Accuracy Default PTP Profile**, White Rabbit achieves **sub-nanosecond accuracy and picosecond precision** over ~10 km of fiber across thousands of nodes while carrying normal Gigabit Ethernet data. It eliminates PTP's unknowns with three hardware layers:

```text
  +--------------------------------------------------+
  | 3. CALIBRATED ASYMMETRY (Single-fiber WDM)       |
  |    1310nm/1490nm + link alpha + per-SFP delays   |
  +--------------------------------------------------+
  | 2. PHASE MEASUREMENT (DDMTD)                     |
  |    Stretches sub-ns phase gap to ps resolution   |
  +--------------------------------------------------+
  | 1. SyncE (PHY-layer frequency lock)              |
  |    PLL locks every node to master bit-stream     |
  +--------------------------------------------------+
  | 0. Standard PTP two-way packet exchange          |
  |    Coarse time-of-day at ~8 ns granularity       |
  +--------------------------------------------------+
```

**1. Synchronous Ethernet (SyncE — ITU-T G.8261/G.8262/G.8264):** Instead of free-running on a ±100 ppm crystal, each Physical Layer (PHY) transceiver uses a Phase-Locked Loop (PLL) to recover frequency directly from the incoming bit stream (locked to a ±4.6 ppm Ethernet Equipment Clock spec) and drives its own transmitter with that clock. Frequency propagates hop-by-hop with zero packet queueing. Ethernet Synchronization Messaging Channel (ESMC) frames carry 4-bit Synchronization Status Message (SSM) quality levels to select the best source and prevent timing loops. SyncE delivers *rate only* (no time-of-day), turning a hard drifting-clock tracking problem into measuring one constant phase offset.

**2. Digital Dual-Mixer Time Difference (DDMTD):** A 125 MHz Ethernet clock has an 8 ns period—too coarse for sub-nanosecond sync. DDMTD samples both `clk_A` and `clk_B` using a deliberately mistuned helper clock (`125 MHz × (1 - 1/N)`), creating two slow beat signals via the stroboscope effect (intentional aliasing):

```text
  clk_A (125 MHz) --+
                    +-> sample w/ clk_helper -> beat A
  clk_B (125 MHz) --+    (125 MHz*(1-1/N))
                    +-> sample w/ clk_helper -> beat B

  Real phase gap: ~10 ps   -> Magnified: ~10 ps x N
  (plain digital counter resolves ps; catches bit-slip)
```

Because Serializer/Deserializer (SerDes) receivers lock onto a different bit boundary on every link-up, DDMTD also measures and folds in per-link-up bit-slip phase automatically so a link flap never silently shifts the clock.

**3. Single-Fiber WDM & `alpha` Calibration:** White Rabbit runs bidirectionally over a **single strand** using Wavelength-Division Multiplexing (WDM—typically 1310 nm one way, 1490 nm the other), making physical fiber length identical by construction. Chromatic dispersion still gives the two colors slightly different refractive indices, so White Rabbit subtracts factory-calibrated fixed transceiver delays (`δ_txm, δ_rxs, δ_txs, δ_rxm`) and splits the pure fiber round-trip using a measured link ratio `α`:

```text
  delay_MM = d_txm + d_rxs + d_txs + d_rxm + d_ms + d_sm
  d_ms / d_sm = 1 + alpha

  d_ms = ((1 + alpha) / (2 + alpha))
         x (delay_MM - sum_of_fixed_delays)
```

| Dimension | Standard PTP | White Rabbit |
| :--- | :--- | :--- |
| Frequency lock | Packet servo | SyncE PHY PLL |
| Phase resolution | Clock tick (~ns) | DDMTD (~ps) |
| Path symmetry | Assumed 50/50 | 1 fiber + `alpha` |
| Typical accuracy | `50 ns – 1 µs` | **Sub-nanosecond** |

### 3.3 GNSS Grandmasters, Disciplining & Holdover Math

Distribution requires a root traceable to UTC: a Global Navigation Satellite System (GNSS—GPS, Galileo, GLONASS, BeiDou) receiver tracking ≥4 satellites to solve position and time. Grandmasters split outputs across three channels (mirroring White Rabbit's coarse+fine design and ITCH's seconds+nanoseconds): **1 Pulse Per Second (1 PPS)** gives a sub-ns rising edge for *when* the second starts, **10 MHz** provides clean frequency, and **NMEA/serial** says *which* second it is.

A Proportional-Integral-Derivative (PID) disciplining servo continuously **slews** (adjusts frequency) the local oscillator to track GNSS—never **stepping** in production, which breaks monotonicity. A quieter Rubidium oscillator lets you run a slower servo loop that filters out more GNSS atmospheric noise than a fast OCXO loop.

**Holdover math & GNSS threat model:** GNSS arrives at `~ -130 dBm` from 20,000 km away and is routinely jammed or spoofed. To hold within `1 µs` during an 8-hour (`28,800 s`) GNSS outage:

```text
  required_rate = 1000 ns / 28,800 s
                = 0.0347 ns/s  ~=  0.035 ppb (35 ppt)
```

35 parts per trillion rules out every quartz crystal/OCXO and mandates a **Rubidium** or **Cesium** atomic holdover reference. Production defense-in-depth stacks sky-view/choke-ring antennas (rejecting ground jammers), multi-constellation receivers, spoof sanity checks, dual-roof grandmasters with pinned Best Master Clock Algorithm (BMCA) priorities, and an independent out-of-loop monitor probe.

### 3.4 Hardware Timestamping & Tick-to-Trade Taps

Every layer between the optical fiber and your application adds host jitter that has nothing to do with the network:

```text
  fiber -> SFP (~ns fixed)
            v
        [PHY / SerDes] <- TAP 1: SFD HW ts (GOLD: ~ns)
            v
           [MAC]       <- TAP 2: MAC HW ts (~ns)
            v
         [PCIe DMA]    (hundreds of ns, variable)
            v
        [Driver IRQ]   <- TAP 3: SW ts (~us jitter)
            v
        [Socket/App]   <- TAP 4/5: kernel + scheduling
```

Hardware timestamps trigger on the Ethernet **Start of Frame Delimiter (SFD)** so frame length does not skew the reading. To dissect a full tick-to-trade pipeline, combine an external passive optical Layer-1 (L1) tap (`T0`, `T5`) with NIC/FPGA hardware timestamps (`T1`, `T4`) and anchored userspace `rdtscp` (`T2`, `T3`):

```text
  Exchange ---> [L1 Optical Tap: T0 / T5] ---> Exchange
                   |                  ^
                   v                  |
              [NIC RX: T1]       [NIC TX: T4]
                   |                  ^
                   v                  |
              [Parse T2 ---> Strategy T3] (rdtscp)
```

**Worked budget (tap-to-host synced to ±20 ns):** Given `T0=0`, `T1=118`, `T2=402`, `T3=585`, `T4=742`, `T5=860` ns:

```text
  wire-to-wire = T5 - T0 = 860 ns  +/-  0 ns (1 clock!)
  ingress      = T1 - T0 = 118 ns  +/- 20 ns (cross-box)
  parse+book   = T2 - T1 = 284 ns  +/-  0 ns (same host)
  decision     = T3 - T2 = 183 ns  +/-  0 ns (same host)
  egress       = T4 - T3 = 157 ns  +/-  0 ns (same host)
  tap egress   = T5 - T4 = 118 ns  +/- 20 ns (cross-box)
```

Notice two invariants: (1) `T5 - T0` from a single L1 tap cancels clock sync error completely; (2) sub-intervals must sum to `T5 - T0` (`118+284+183+157+118 = 860`)—any mismatch exposes a mid-capture clock step.

To bridge fast, epochless `rdtscp` (or Java Foreign Function & Memory / JNI wrappers around `rdtscp`; see [Ch 06](06-low-latency-java-aeron-chronicle-disruptor.md)) to the NIC's PHC (`/dev/ptp0`), pin threads per socket (invariant `constant_tsc + nonstop_tsc` is guaranteed per-socket, not cross-socket) and periodically fit a line using kernel-bracketed `PTP_SYS_OFFSET_EXTENDED` reads (`sys_before → phc_read → sys_after`), keeping `(sys_after - sys_before) / 2` as an explicit error bar.

Finally, cross-check `your_T0 - venue_ts` against exchange feed timestamps (e.g., Nasdaq TotalView-ITCH 5.0's 6-byte ns-since-midnight field; see [Ch 02](02-market-data-protocols-itch-ouch-sbe.md)). If `your_T0 - venue_ts < 0`, your clock is broken—wire that causality-inversion alert on day one.

---

## 4. In Production & Live Inspection

**Real-world timing infrastructure:**
* **White Rabbit Collaboration (launched 2024):** Brings CERN, INFN, Nikhef, Fermilab, Safran, Deutsche Bahn, and **Jump Trading** onto one industrial standard (IEEE 1588-2019 HA profile; White Rabbit Switch v4 development; best nodes quote `<100 fs` integrated jitter across `100 Hz–20 MHz`, aligned with ITU-T G.8273.2 Class C/sub-ns classes).
* **Arista 7130 series (ex-Metamako 7130LBR/7132LB/7135LB/7135V):** The standard colocation L1 optical tap and mux platform—`~4 ns` L1 port-to-port latency, `~39 ns` **MetaMux**, up to 3 FPGAs, and sub-ns **MetaWatch** capture timestamping.
* **Meta's Open Compute Project (OCP) Time Card & `fbclock`:** Open-hardware PCIe grandmaster (GNSS + miniature atomic clock + FPGA) paired with open-source `ptp4u` (>1M concurrent PTP clients per box), `oscillatord`, `ptpcheck`, and `fbclock`. Instead of a point estimate, `fbclock` (like Google Spanner's TrueTime) returns a **Window of Uncertainty (WOU)** `{earliest, latest}` combining GNSS (~12 ns), atomic (~43 ns), `ts2phc` (~30 ns), and `ptp4l` (~61 ns) variances into `~92 ns` std dev and `~436 ns` 6-nines WOU (live sample `694 ns`), verified out-of-loop by a Calnex Sentinel probe.

**Regulatory compliance:** Markets in Financial Instruments Directive II (MiFID II) Regulatory Technical Standard 25 (RTS 25, EU 2017/574) sets strict EU bounds, while US Consolidated Audit Trail (CAT) rules under FINRA Rule 6820 reference the National Institute of Standards and Technology (NIST) atomic clock:

| Regime / Scope | Max UTC Skew | Granularity |
| :--- | :--- | :--- |
| EU RTS 25 (HFT / `<1 ms` venue) | **100 µs** | **1 µs** |
| EU RTS 25 (`≥1 ms` / non-HFT) | `1 ms` | `1 ms` |
| EU RTS 25 (voice / manual) | `1 s` | `1 s` |
| US FINRA 6820 / CAT (elec.) | **50 ms** (NIST) | Per CAT plan |

RTS 25 mandates auditable UTC traceability; FINRA Rule 6820 requires daily pre-open sync and 5-year log retention (1 s for manual events). Auditors ask five questions: (1) physical UTC source path, (2) measured worst-case divergence, (3) GNSS holdover spec & halt threshold, (4) historical sync proof for any past timestamp, and (5) **independent out-of-loop verification** that catches a confidently lying grandmaster. RTS 25 (`100 µs`) is ~3 orders looser than HFT P&L needs—compliance is the floor, never the target.

**Live Linux inspection (`ethtool` & `linuxptp`):** On Linux, `ts2phc` steers a PHC from 1 PPS, `ptp4l` runs PTP to steer the PHC, and `phc2sys` bridges PHC to `CLOCK_REALTIME`. Applications request `SO_TIMESTAMPING` with `SOF_TIMESTAMPING_RX_HARDWARE`, `TX_HARDWARE`, and `RAW_HARDWARE` (configured via `ETHTOOL_MSG_TSCONFIG_SET/GET` netlink rather than legacy `SIOCSHWTSTAMP`); HW timestamps return in `scm_timestamping.ts[2]` via the socket error queue (SW in `ts[0]`). With stacked PHCs (PHY behind switch behind NIC), the outermost PHC wins.

```bash
# 1. Inspect NIC HW timestamping & PHC index (/dev/ptpN)
ethtool -T eth0

# 2. Query live ptp4l offset, path delay & GM identity
pmc -u -b 0 'GET CURRENT_DATA_SET' 'GET TIME_STATUS_NP'

# 3. Compare PHC directly against CLOCK_REALTIME
phc_ctl /dev/ptp0 cmp
```

Operate timing with an explicit Service Level Objective (SLO) tied to your WOU:

| SLO Tier | UTC WOU Bound | Automated Action |
| :--- | :--- | :--- |
| Green | `< 100 ns` | Normal trading & attribution |
| Amber | `100 ns – 10 µs` | Flag stamps, page timing team |
| Red | `10 – 100 µs` | Pause latency attribution |
| Black | `> 100 µs` | Halt RTS 25-regulated stamps |

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

**1. Timescales and the 37-second bug.** International Atomic Time (TAI) never inserts leap seconds; **UTC = TAI − 37 s** (unchanged since Dec 2016); **GPS = TAI − 19 s**. PTP runs natively on TAI and advertises `currentUtcOffset` in `Announce` messages. Misconfiguring or double-applying that offset produces a sub-nanosecond-stable clock that is silently off by exactly **37 s, 19 s, or 18 s**. Always alarm on integer-second skew. Although the General Conference on Weights and Measures (CGPM) resolved in Nov 2022 to abolish leap seconds by 2035, until then **never leap-smear** a regulated trading path (smearing biases UTC by up to 0.5 s).

**2. Silent production failures that green dashboards hide:**
* **Fiber re-patching breaks `alpha`:** A sudden step in `ptp4l` path delay means someone swapped a patch cable; your calibrated asymmetry is now invalid even though reported offset returns to `0 ns`.
* **BMCA grandmaster flap:** An unpinned election silently demoting your primary GM drops accuracy by orders of magnitude while every host stays "locked". Pin BMCA priorities and alert on GM identity changes.
* **Plain switches under market bursts:** Non-BC/TC PTP looks single-digit-ns clean while idle, then blows up by microseconds from asymmetric queueing right when volatility spikes. Every hop in a PTP path must be a BC or TC.

**3. When NOT to over-optimize:**
* **Wire-to-wire only:** A single passive L1 tap (`T5 - T0`) needs zero cross-host clock sync; you only need a timing plane to attribute internal hops (`T1..T4`) or compare across racks/venues.
* **Tier your fleet:** Deploy White Rabbit on grandmasters and capture/measurement taps, BC/TC PTP on trading hosts, and `chrony` (+HW ts) on back-office/CAT hosts. Never put a GNSS antenna on every trading server (roof runs, multiplied spoofing surface, no auditable cross-host agreement) or White Rabbit on risk-reporting boxes.
* **Cloud & logical clocks:** Cloud PTP (µs-class) works well for non-colocated services but is 3 orders short of colo HFT. Keep sequence numbers for gap detection and replay determinism ([Ch 02](02-market-data-protocols-itch-ouch-sbe.md)); pair them with physical clocks for duration and attestation.

---

## 6. 60-Second Cheat Sheet

* **Latency is a subtraction:** At ~350 ns FPGA tick-to-trade, 5 µs NTP skew is 10× the signal and inverts causality; light in fiber travels `~4.9 ns/m` (~20 cm/ns).
* **Syntonization ≠ synchronization:** Lock tick *rate* (SyncE / `System.nanoTime`) and *epoch* (PTP / UTC) separately; constant offset cancels in subtraction, wander does not.
* **PTP's asymmetry floor:** Every nanosecond of TX/RX path asymmetry becomes `0.5 ns` of permanent, undetectable offset bias (`(d_ms - d_sm) / 2`).
* **White Rabbit = 3 hardware fixes:** SyncE PHY PLL (kills drift) + DDMTD beat-frequency phase detector (ps precision, catches SerDes bit-slip) + single-fiber WDM with calibrated `alpha` & SFP delays (kills asymmetry).
* **Rubidium buys holdover, not GNSS accuracy:** Holding `<1 µs` across an 8-hour GNSS jamming/spoofing outage requires `~0.035 ppb` (35 ppt), forcing atomic holdover + dual roofs + an out-of-loop probe.
* **Tap at the wire, report an interval:** Stamp at the L1 tap or PHY SFD (`SO_TIMESTAMPING` `RAW_HARDWARE`), bracket PHC-to-TSC fits (`PTP_SYS_OFFSET_EXTENDED`), and publish a WOU (`{earliest, latest}`), never a bare point.
* **Watch the 37 s bug & compliance floor:** Alarm on integer-second TAI/UTC errors and `your_T0 < venue_ts`; MiFID II RTS 25 (`100 µs` / `1 µs`) and US CAT (`50 ms`) are 3–5 orders looser than HFT P&L needs.

---

**Previous:** [03. Limit Order Book & Matching Engine](03-limit-order-book-and-matching-engine.md) | **Index:** [HFT & Low-Latency](README.md) | **Next:** [05. Mechanical Sympathy & Branchless C++](05-mechanical-sympathy-and-branchless-cpp.md)
