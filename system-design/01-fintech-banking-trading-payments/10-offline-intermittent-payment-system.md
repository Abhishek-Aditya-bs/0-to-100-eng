# Design a Payment System Working Under Offline / Intermittent Connectivity

> **Target Context:** Edge FinTech & Payments (Apple Pay Express Transit, Walmart POS, Amazon Retail, Airlines, UPI Lite)

---

## 1. Problem Overview & Core Architectural Tension

An Offline / Intermittent Payment System enables buyers and merchants—such as subway turnstiles deep underground, Walmart supercenters during a regional fiber cut, in-flight aircraft cabins at 35,000 feet, rural kiosks, and Amazon checkout lanes—to authorize and complete payments in **under 300 milliseconds with zero live connection** to the issuing bank or payment cloud, and then accurately clear and settle funds once connectivity returns. By the CAP theorem, when a network partition (`P`) severs the edge terminal from the banking core, a payment system that refuses to drop sales must choose **Availability (`A`)** over **Global Linearizability (`C`)**.

In payments, giving up real-time global consistency is terrifying: the terminal cannot ask the bank *"Does this account still have $50?"* or *"Was this card reported stolen two minutes ago?"* Three core architectural tensions define this problem at scale:

1. **Zero Double-Spend vs. Zero Network Round-Trips:** Without a live central ledger, a malicious or bankrupt payer can attempt to clone a credential or spend the same $50 across ten disconnected terminals in five minutes. Solving this cleanly forces a **dual-rail architecture**: **Hardware-Enforced Pre-Funded Offline Wallets** (zero credit risk via Secure Element monotonic counters, e.g., Apple Pay Express Transit / UPI Lite) alongside **Risk-Capped Store-and-Forward (SAF) Deferred Auth** (bounded merchant credit risk for standard credit/debit cards).
2. **Sub-300ms Edge Authorization vs. Cryptographic & Fraud Rigor:** A rush-hour transit turnstile must authenticate a tap and open its barrier in `< 300ms` (including NFC radio overhead); a grocery lane cannot freeze on 30-second network timeouts. Yet every offline approval must cryptographically prove the card or device is genuine (anti-counterfeit), unrevoked (local hotlist check), and within floor/velocity caps—all on constrained edge hardware.
3. **Exactly-Once Deferred Settlement vs. Post-Partition Chaos:** When 500 Walmart stores or 100,000 transit validators reconnect after a 4-hour outage, tens of millions of queued transactions surge into the cloud simultaneously—out of order, with drifted device clocks, duplicate upload retries, and cards that now bounce with Insufficient Funds (NSF). The clearing plane must guarantee **zero duplicate debits** while recovering bad debt without DDoSing issuer networks.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Dual-Mode Offline Payment Execution:** Support both **(a) Pre-Funded Hardware Offline Wallets** (balance stored and decremented inside a tamper-resistant Secure Element / TEE with cryptographic receipts) and **(b) Deferred-Auth Store-and-Forward (SAF)** for standard EMV contactless/chip cards under merchant floor limits.
2. **Offline Cryptographic Verification & Risk Controls:** Execute EMV Offline Data Authentication (SDA/DDA/CDA), enforce per-transaction floor limits and cumulative offline velocity counters, and check locally cached Revocation Lists (Hotlists / Deny-Lists).
3. **Tamper-Evident Edge Journaling & Opportunistic Sync:** Persist encrypted, hash-chained transaction logs on the terminal (and local store controller) and automatically drain them in resumable, idempotent batches whenever connectivity resumes (LTE failover, Wi-Fi dock, aircraft gate link).
4. **Deferred Clearing, Conflict Resolution & NSF Recovery:** Reconcile queued offline transactions against online issuer rails upon reconnect, resolve deferred NSF declines via automated debt-recovery retries + rapid card deny-listing, and maintain an immutable double-entry ledger.
5. **Edge Control Plane Distribution:** Periodically distribute signed CA Public Keys, dynamic risk/floor-limit policies, and compact delta Revocation Lists down to edge terminals.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Offline Auth Latency** | `< 300ms` p99 end-to-end for transit NFC tap; `< 500ms` p99 for retail POS offline approval (zero WAN dependency). |
| **Edge Availability** | **99.999%** payment acceptance during WAN outages lasting up to **72 hours** (bounded by risk policy TTL). |
| **Financial Correctness** | **Zero duplicate charges** across retries/failovers; **zero counterfeit approvals**; **zero double-spend** on pre-funded SE wallets; SAF bad-debt loss capped `< 0.15%` of offline GMV. |
| **Durability & Integrity** | **Zero edge transaction loss** (`RPO = 0` via fsync WAL + local store mirror); cryptographic hash-chaining to detect log deletion or tampering. |
| **Reconnect Drain SLA** | Drain a 4-hour regional outage backlog within **`< 15 minutes`** of link restoration without degrading live online checkouts (`p99 < 800ms`). |
| **Security & Compliance** | **PCI-DSS / PCI-PTS / EMVCo L1–L3** compliant; Point-to-Point Encryption (P2PE) so raw PANs never exist in plaintext on terminal disk; Hardware Security Module (HSM) & Secure Element key isolation. |

### Out of Scope
- Physical NFC antenna RF modulation and ISO/IEC 14443 link-layer engineering.
- Unbounded multi-hop offline peer-to-peer (P2P) cash forwarding between arbitrary untrusted consumer phones without a Secure Element.
- Retail inventory, SKU pricing, or full ERP accounting software (we own the Payment Terminal Kernel/SDK, Store Edge Gateway, and Cloud Clearing/Risk planes).

---

## 3. Back-of-the-Envelope Estimations

Assume a global edge-payments platform at **Walmart + Major Metro Transit + Apple/UPI-Lite** scale: **2M active edge terminals** (500K retail POS lanes, 1M transit turnstiles/validators, 500K mobile/in-flight/micro-merchant readers) processing **100M total transactions/day**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Total Payment Volume** | 100M txns/day | **~1,160 TPS avg, ~10K TPS peak** |
| **Baseline Offline Share (15%)** | Transit tunnels, flights, UPI Lite, rural | **15M txns/day (~175 TPS avg)** |
| **Regional Outage Offline Spike** | 40% traffic offline during ISP/PSP outage | **~4,000 TPS offline accumulation** |
| **Reconnect Settlement Surge** | 500K terminals × 4-hr outage = 20M txns drained in 15 min (900s) | **~22,200 TPS burst** (~19x avg!) |
| **Edge Local Storage (72-hr)** | Busy lane/gate: 3K txns/day × 3d × 2 KB encrypted EMV payload | **~18 MB / terminal** |
| **Store Controller Mirror (72-hr)** | 40-lane Walmart supercenter × 18 MB | **~720 MB / store** |
| **Revocation / Deny-List Size** | 5M blocked/NSF card tokens -> Cuckoo Filter (~12 bits/item) | **~7.5 MB full; ~50 KB/hr delta** |
| **Cloud Ledger & Audit (5-Yr)** | 100M/day × 1.5 KB × 365 × 5 | **~274 TB** (13.5 TB hot 90d) |
| **SAF Credit Exposure Math** | Without caps: 100K rogue taps × $50 = **$5M/hr**. With $25–$50 floor + $150 velocity cap + 15m delta CRL: | **`< 0.15%` net bad-debt loss** |

### Architectural Implications
- **The Reconnect Burst (22.2K TPS) Breaks Direct Clearing:** A single regional ISP recovery unleashes nearly 20x normal online traffic. Terminals must upload into an **elastic Cloud Sync Buffer (Kafka)** that ACKs fast, while downstream clearing workers drain into external PSP/issuer rails through **priority-isolated Token Buckets** so reconnecting stores never starve live online checkouts.
- **Compact Probabilistic Deny-Lists Fit on Constrained Edge Hardware:** Shipping 5M raw revoked credentials (~80–160 MB) over flaky 2G/3G transit links is prohibitive. Encoding revocations as a **~7.5 MB Cuckoo Filter** plus **~50 KB signed hourly deltas** fits comfortably inside a 64 MB terminal RAM budget and updates in seconds.
- **Two-Tier Edge Durability is Cheap and Mandatory:** 72 hours of offline retail receipts takes only **18 MB per lane** (720 MB per supercenter). Mirroring every terminal write over the local store LAN to a battery-backed **Store Edge Controller** eliminates single-terminal hardware-loss risk during multi-day WAN outages.

---

## 4. Core Entities & Data Model

Because this system spans disconnected physical environments and a globally reconciled cloud ledger, data ownership splits cleanly into an **Edge Data Plane** (terminal + optional store controller) and a **Cloud Clearing & Risk Plane**. Two invariant financial rules govern both planes:
1. **Integer minor units only (`BIGINT` + ISO-4217 currency)**—zero floating-point math.
2. **Append-only financial history**—both the edge journal and the cloud double-entry ledger are immutable; NSF failures, chargebacks, and bad-debt write-offs are recorded strictly as compensating entries.

### Storage Engine Selection
| Layer / Workload | Engine | Why |
| :--- | :--- | :--- |
| **Terminal Offline Journal & Risk State** | **SQLite (WAL mode) + SQLCipher** (key sealed in TPM/SE) | Zero-admin embedded ACID durability (`fsync` per tap), `< 2ms` local writes, full-disk encryption, runs on embedded Linux/RTOS POS. |
| **Pre-Funded Offline Wallet State** | **Hardware Secure Element (SE) / eSE / GlobalPlatform Applet** | Tamper-resistant isolated flash & monotonic counter (`ATC`); survives OS root/compromise; prevents state-rollback double-spend. |
| **Store Edge Controller (Multi-Lane Retail)** | **Local 2-Node PostgreSQL / Raft Store** (on UPS) | Cross-lane velocity aggregation (stops card-hopping across 40 Walmart registers) and survives individual POS hardware failure. |
| **Cloud Clearing, Debt Recovery & Ledger** | **Sharded PostgreSQL** (sharded by `instrument_token_id`) + **Append-Only Partitioned Ledger** | Single-shard ACID deduplication, ATC ordering, NSF debt state machine, and balanced `SUM(DR) == SUM(CR)` journals. |
| **Sync Ingestion & Replay Buffer** | **Apache Kafka** (partitioned by `instrument_token_id`) | Absorbs 22K+ TPS reconnect bursts while preserving per-card ordering for downstream clearing workers. |
| **Deny-List & Policy Distribution** | **Object Store (S3) + Global CDN** | Cheap, cached, cryptographically signed static snapshots and delta patches served to 2M terminals. |

### Concrete Schema Outline

#### A. Edge Terminal Encrypted Journal (SQLite WAL + SQLCipher)
```sql
CREATE TABLE edge_txn_journal (
  terminal_seq_no      INTEGER PRIMARY KEY AUTOINCREMENT, -- Strict monotonic gap detector
  txn_idempotency_key  TEXT    NOT NULL UNIQUE,           -- sha256(term_id|seq|token|atc)
  offline_mode         TEXT    NOT NULL,                  -- 'PREFUNDED_SE' | 'SAF_DEFERRED'
  instrument_token_id  TEXT    NOT NULL,                  -- Salted PAR / tokenized card ID
  card_atc             INTEGER NOT NULL,                  -- EMV Application Txn Counter
  amount_minor         INTEGER NOT NULL,
  currency_code        TEXT    NOT NULL,
  p2pe_emv_blob        BLOB    NOT NULL,                  -- HSM-encrypted PAN/Track + EMV TC/ARQC
  terminal_utc_ts      TEXT    NOT NULL,                  -- Derived from trusted monotonic offset
  prev_entry_hmac      BLOB    NOT NULL,                  -- Hash-chain link to seq_no - 1
  entry_hmac           BLOB    NOT NULL,                  -- HMAC(K_term_log, prev || fields)
  sync_status          TEXT    NOT NULL DEFAULT 'QUEUED', -- QUEUED | UPLOADED | ACKED
  created_mono_ms      INTEGER NOT NULL                   -- Hardware monotonic uptime ms
);
CREATE INDEX idx_edge_sync ON edge_txn_journal (sync_status, terminal_seq_no);
```

#### B. Cloud Clearing, Pre-Funded Wallet & Debt Recovery (Sharded PostgreSQL)
```sql
-- 1. Offline Transactions (Deduplicated clearing record, sharded by instrument_token_id)
CREATE TABLE offline_transactions (
  instrument_token_id  UUID        NOT NULL,              -- Shard Key (PAR / Wallet ID)
  txn_idempotency_key  CHAR(64)    NOT NULL,              -- Deterministic dedup key
  terminal_id          UUID        NOT NULL,
  merchant_id          UUID        NOT NULL,
  terminal_seq_no      BIGINT      NOT NULL,
  card_atc             INTEGER     NOT NULL,
  offline_mode         VARCHAR(16) NOT NULL,              -- PREFUNDED_SE | SAF_DEFERRED
  amount_minor         BIGINT      NOT NULL,
  currency_code        CHAR(3)     NOT NULL,
  clearing_status      VARCHAR(24) NOT NULL,              -- RECEIVED|CLEARING|SETTLED|NSF_DEBT|WRITTEN_OFF
  terminal_utc_ts      TIMESTAMPTZ NOT NULL,
  cloud_received_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  psp_txn_id           VARCHAR(128),
  PRIMARY KEY (instrument_token_id, txn_idempotency_key),
  UNIQUE (terminal_id, terminal_seq_no)                   -- Enforces per-terminal seq integrity
);

-- 2. Pre-Funded Offline Wallet Shadow Account (Mirrors SE escrow pool)
CREATE TABLE offline_wallet_accounts (
  instrument_token_id  UUID        PRIMARY KEY,           -- Wallet ID (matches SE applet)
  user_id              UUID        NOT NULL,
  escrow_balance_minor BIGINT      NOT NULL CHECK (escrow_balance_minor >= 0),
  max_offline_cap      BIGINT      NOT NULL,              -- e.g., 50000 ($500 / INR 2000 UPI Lite)
  last_reconciled_atc  INTEGER     NOT NULL DEFAULT 0,
  se_public_key_pem    TEXT        NOT NULL,              -- Verifies hardware SE signatures
  updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 3. Deferred NSF Debt Recovery & Deny-List State
CREATE TABLE debt_recovery_cases (
  instrument_token_id  UUID        NOT NULL,              -- Shard Key
  case_id              UUID        NOT NULL,
  total_debt_minor     BIGINT      NOT NULL,
  currency_code        CHAR(3)     NOT NULL,
  status               VARCHAR(20) NOT NULL,              -- ACTIVE_DENYLIST|RECOVERED|WRITTEN_OFF
  retry_count          SMALLINT    NOT NULL DEFAULT 0,
  next_retry_at        TIMESTAMPTZ,
  denylist_version     BIGINT      NOT NULL,              -- Monotonic CRL version when added
  PRIMARY KEY (instrument_token_id, case_id)
);

-- 4. Append-Only Double-Entry Ledger (Partitioned by posted_at month)
-- Invariant: SUM(debit) == SUM(credit) per journal_id
CREATE TABLE ledger_entries (
  journal_id      UUID        NOT NULL,
  entry_seq       SMALLINT    NOT NULL,
  account_code    VARCHAR(64) NOT NULL, -- OFFLINE_ESCROW | DEFERRED_AR | CASH_CLEARING | BAD_DEBT
  direction       CHAR(1)     NOT NULL, -- 'D' or 'C'
  amount_minor    BIGINT      NOT NULL CHECK (amount_minor > 0),
  currency_code   CHAR(3)     NOT NULL,
  ref_txn_key     CHAR(64)    NOT NULL,
  posted_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (posted_at, journal_id, entry_seq)
) PARTITION BY RANGE (posted_at);
```

---

## 5. API & System Interface Contract

All edge-to-cloud APIs authenticate via **Mutual TLS (mTLS)** using hardware-provisioned terminal client certificates (stored in the terminal TPM/SE), and every write carries a deterministic idempotency key.

### 1. Edge Local Offline Authorization (Internal NFC Kernel Contract)
Executed strictly in-process between the EMV/NFC reader and the buyer's card/phone Secure Element (`< 300ms`, zero WAN calls):
```json
{
  "terminal_id": "term_walmart_0412_lane07",
  "unpredictable_number": "9A4F2C10",
  "amount_minor": 1850,
  "currency_code": "USD",
  "selected_mode": "PREFUNDED_SE",
  "card_response": {
    "instrument_token_id": "par_88a1f3...",
    "atc": 412,
    "cryptogram_type": "TC",
    "cda_signature_hex": "3045022100e8a1...",
    "se_balance_after_minor": 3150
  },
  "decision": "OFFLINE_APPROVED"
}
```

### 2. Opportunistic Resumable Batch Sync (Terminal / Store Controller -> Cloud)
```http
POST /v1/edge/sync/batches
Idempotency-Key: batch_term0412_seq_1001_1050
X-Terminal-Cert-FP: sha256:7b91e4...
```
**Request:**
```json
{
  "terminal_id": "term_walmart_0412_lane07",
  "batch_start_seq": 1001,
  "batch_end_seq": 1050,
  "anchor_prev_hmac": "a84c91...",
  "transactions": [
    {
      "terminal_seq_no": 1001,
      "txn_idempotency_key": "e3b0c44298fc...",
      "offline_mode": "SAF_DEFERRED",
      "instrument_token_id": "par_55d9e1...",
      "card_atc": 88,
      "amount_minor": 2499,
      "currency_code": "USD",
      "terminal_utc_ts": "2026-12-20T10:12:04Z",
      "p2pe_emv_blob_b64": "AQIDBAUG...",
      "entry_hmac": "f2190b..."
    }
  ]
}
```
**Response (`200 OK` — Per-Item Acknowledgment for Safe Local Compaction):**
```json
{
  "batch_status": "PROCESSED",
  "highest_contiguous_seq_acked": 1050,
  "cloud_signed_time_attestation": {
    "cloud_utc": "2026-12-20T12:15:00Z",
    "signature": "MEUCIQD..."
  },
  "results": [
    { "terminal_seq_no": 1001, "status": "ACCEPTED" }
  ]
}
```
*(Terminals mark a row `ACKED` and eligible for compaction ONLY after receiving its explicit `ACCEPTED` or `DUPLICATE` ack. The piggybacked `cloud_signed_time_attestation` re-anchors the terminal's monotonic clock on every sync!)*

### 3. Delta Revocation List & Risk Policy Pull (Edge -> CDN / Control Plane)
```http
GET /v1/edge/control/sync?terminal_group=nyc_transit&since_version=4820
```
**Response (`200 OK`):**
```json
{
  "current_version": 4824,
  "mode": "DELTA",
  "revocations_add": ["hmac_par_91ab...", "hmac_par_04cd..."],
  "revocations_remove": ["hmac_par_77ef..."],
  "risk_policy": {
    "saf_floor_limit_minor": 3500,
    "max_offline_ttl_seconds": 86400,
    "force_online_velocity_count": 5
  },
  "ca_key_updates": [],
  "bundle_signature": "MEYCIQC..."
}
```
*(If a terminal has been offline for >7 days and falls behind the delta retention window, the server returns `"mode": "FULL_SNAPSHOT"` with a signed CDN URL to the ~7.5 MB Cuckoo Filter binary.)*

### 4. Pre-Funded Offline Wallet Top-Up (Online Provisioning)
```http
POST /v1/wallets/{wallet_id}/offline-load
Idempotency-Key: load_w991_20261220_01
```
**Request:** `{ "amount_minor": 5000, "currency_code": "USD", "funding_token_id": "pm_tok_991", "current_se_atc": 412 }`
**Response (`200 OK`):** Returns a signed **Issuer Load Script** (`load_cryptogram` bound to `atc = 413`) that the mobile app passes into the device's Secure Element; once the SE commits `balance += 5000`, the app returns the SE's `load_confirm_mac` to finalize escrow accounting.

### 5. Self-Service Debt Settlement (Unblocking a Denied Rider/Card)
```http
POST /v1/recovery/settle-debt
Idempotency-Key: debt_clear_par55d9_01
```
**Request:** `{ "instrument_token_id": "par_55d9e1...", "payment_token_id": "pm_tok_backup" }`
*Synchronously charges the backup payment method, closes `debt_recovery_cases`, and pushes an immediate `revocations_remove` delta to unblock the rider's card across transit gates within 1–5 minutes.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture isolates an **autonomous, cryptographically self-sufficient Edge Zone** from an **elastic, rate-paced Cloud Clearing & Control Plane**, bridged by an unreliable WAN link.

```text
+======================= EDGE ZONE (OFFLINE CAPABLE) ========================+
| +------------------+  NFC (<300ms)  +-----------------------------------+  |
| | Buyer Credential |<-------------->| Edge Terminal / Transit Gate      |  |
| | - EMV Chip / CDA |                | - EMV Kernel + P2PE Encryptor     |  |
| | - Phone SE Wallet|                | - Local Risk Engine + Cuckoo CRL  |  |
| +------------------+                | - Encrypted Hash-Chained SQLite   |  |
|                                     +-----------------+-----------------+  |
|                                                       | Store LAN Mirror   |
|                                                       v                    |
|                                     +-----------------------------------+  |
|                                     | Store Edge Controller (Optional)  |  |
|                                     | (Cross-Lane Velocity + UPS Raid)  |  |
|                                     +-----------------+-----------------+  |
+=======================================================|====================+
                                                        | Intermittent WAN
                                         (mTLS + Backoff| + Jitter)
                                                        v
+==================== CLOUD CLEARING & CONTROL PLANE ========================+
| +---------------------------+        +----------------------------------+  |
| | Edge Sync Gateway         |        | Control Plane Publisher          |  |
| | (mTLS, Hash-Chain Verify) |        | (CA Keys, Floor Limits, CRL)     |  |
| +-------------+-------------+        +----------------+-----------------+  |
|               |                                       | Signed Snapshots   |
|               v                                       v                    |
| +---------------------------+        +----------------------------------+  |
| | Kafka: edge.txn.ingested  |        | S3 + Global Edge CDN             |  |
| | (Partitioned by Token ID) |        | (Cuckoo Filter + Delta Patches)  |  |
| +-------------+-------------+        +----------------------------------+  |
|               |                                                            |
|    +----------+----------------------+                                     |
|    v                                 v                                     |
| +--+-----------------------+  +------+-------------------------------+     |
| | Pre-Funded SE Reconciler |  | Deferred SAF Clearing Orchestrator   |     |
| | (Verify SE Sig, ATC Gap, |  | (Priority Token Buckets -> Acquirer) |     |
| |  Debit Escrow Ledger)    |  +------+-------------------+-----------+     |
| +-------------+------------+         | Approved          | Deferred NSF    |
|               |                      v                   v                 |
|               |           +----------+--------+  +-------+--------------+  |
|               +---------->| Immutable Double- |  | NSF Debt Recovery &  |  |
|                           | Entry Ledger (PG) |  | Deny-List Publisher  |  |
|                           +-------------------+  +----------------------+  |
+============================================================================+
```

### Offline Write Path Walkthrough (Disconnected NFC Tap, `< 300ms`)
1. **Tap & Mode Negotiation:** Buyer taps an Apple Pay Express Transit phone or EMV contactless card. The terminal detects WAN loss (via local health probe / circuit breaker) and initiates **Offline Auth**.
2. **Cryptographic Card/SE Verification:** The EMV Kernel validates the card's certificate chain against locally cached **CA Public Keys** and runs **CDA (Combined Data Authentication)** with a fresh 4-byte `Unpredictable Number`.
3. **Local Risk & Deny-List Check:**
   - If **Pre-Funded SE Wallet** (`PREFUNDED_SE`): The phone's Secure Element verifies `offline_balance >= amount`, atomically increments its hardware `ATC`, decrements balance, and returns a signed `TC` (Transaction Certificate). Credit risk is **$0**.
   - If **Standard Card (`SAF_DEFERRED`)**: The Risk Engine checks (a) `amount <= saf_floor_limit`, (b) terminal & Store Edge Controller velocity counters, (c) EMV chip's own offline limits (`LCOL`/`UCOL`), and (d) the local **Cuckoo Filter Deny-List**.
4. **Tamper-Evident Persist & Approve:** The terminal P2PE-encrypts sensitive EMV tags with the HSM public key, appends the hash-chained row to encrypted SQLite WAL (`fsync`), asynchronously mirrors it over LAN to the Store Edge Controller, and triggers **Approve / Open Turnstile / Print Receipt**.

### Reconnect & Deferred Settlement Walkthrough
1. **Jittered Reconnect:** When fiber/LTE returns, terminals wait a randomized jitter window (`0–120s`) and upload batches (`50–200` txns/request) via `POST /v1/edge/sync/batches`.
2. **Verify & Buffer:** The **Edge Sync Gateway** verifies the mTLS terminal cert, checks `terminal_seq_no` continuity + `entry_hmac` chain integrity, publishes events to **Kafka** (`edge.txn.ingested`), and returns per-item ACKs + a fresh **Signed Time Attestation** to the terminal.
3. **Dual-Rail Clearing:**
   - **Pre-Funded SE Txns:** The **SE Reconciler** verifies the hardware SE signature, checks `ATC` monotonicity, and posts an instant internal double-entry transfer from `Offline Wallet Escrow` to `Merchant Payable`—no external bank call required!
   - **SAF Deferred Txns:** The **SAF Clearing Orchestrator** consumes from Kafka through a **Tier-1 Token Bucket** (leaving Tier-0 bandwidth reserved for live online checkouts), decrypts the P2PE blob inside the PCI HSM enclave, and submits a **Deferred Authorization / Clearing** message to the acquirer/card network.
4. **Settle or Recover:** Approved SAF charges post to the Immutable Ledger. Declined (`NSF`) charges enter the **Debt Recovery Engine**, which immediately appends the card's `PAR` to the **Deny-List** and schedules compliant recovery retries.

### Control Plane Sync Walkthrough
1. Every 5–15 minutes while online (or immediately upon reconnecting), terminals call `GET /v1/edge/control/sync?since_version=V`.
2. Signed delta patches update the local Cuckoo Filter (adding newly bounced cards, removing riders who paid their debt), refresh rotating CA keys, and adjust dynamic floor limits during elevated fraud waves.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline architecture handles normal intermittent operation cleanly. Real-world edge payments break on **five brutal adversarial and distributed-systems challenges**. Let's engineer through each one.

---

### Deep Dive 1: Cryptographic Offline Auth & Zero-Network Double-Spend Prevention

#### The Bottleneck & Failure Scenario
Without an online bank check, two attacks immediately bankrupt a naive offline payment system:
1. **Credential Cloning / Replay:** An attacker skims a contactless card or copies an offline QR payment token and replays the static payload at 500 disconnected terminals.
2. **Offline Double-Spend:** A user loads `$20` onto a software-only mobile offline wallet, puts the phone in airplane mode, backs up the app's SQLite file, spends `$20` at Store A, restores the backup (rolling back local balance to `$20`), and spends it again at Store B.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Magstripe / Static Offline QR Token** | Works on legacy hardware; tiny payload. | Trivial to clone and replay infinitely offline; unacceptable fraud losses. | Never for real money. |
| **B. Pure Software Offline Wallet (Encrypted Local DB)** | No specialized phone/card hardware required. | Vulnerable to rooted OS memory/filesystem snapshot rollback double-spend. | Low-value loyalty points only. |
| **C. Pure SAF + EMV CDA (Credit/Debit Cards)** | Works with existing billions of EMV cards; prevents cloning via CDA. | Cannot guarantee funds exist; merchant bears bounded NSF credit risk. | Retail POS outages (Walmart) & Tap-to-Ride transit. |
| **D. Hybrid: Pre-Funded Hardware SE Wallet + CDA-Authenticated SAF** | **Zero double-spend & zero credit risk** on SE wallets (Apple Pay Express Transit / UPI Lite / CBDC); universal card fallback via CDA SAF. | Requires Secure Element applet provisioning for pre-funded tier and risk engine for SAF tier. | **Chosen Approach** (Best of both worlds). |

#### Concrete Mechanics
1. **Why EMV CDA Beats SDA and DDA:**
   - **SDA (Static Data Auth):** Issuer signs static card data once at personalization. Terminal verifies the signature offline, *but an attacker can copy that static signature onto a fake card*.
   - **DDA (Dynamic Data Auth):** Card signs a fresh terminal-generated 4-byte `Unpredictable Number (UN)` using its card-unique private key inside the chip. Stops static cloning, *but doesn't bind the signature to the transaction amount or cryptogram* (vulnerable to wedge/man-in-the-middle attacks).
   - **CDA (Combined Data Auth — Required):** The chip signs the `UN`, transaction `amount`, `currency`, `ATC`, and Transaction Certificate (`TC`) **together in one RSA/ECC signature** inside the silicon. Neither the card nor the amount can be cloned or tampered with offline.
2. **Hardware Secure Element (SE) Anti-Rollback Double-Spend Defense:**
   - On Apple Pay Express Transit (eSE / FeliCa), UPI Lite (on-device SE/TEE), or EMV Offline Stored Value cards, the wallet balance (`offline_balance`) and strictly increasing **Monotonic Counter (`ATC`)** live inside tamper-resistant hardware silicon.
   - Spending `$5` executes an atomic hardware instruction: `IF offline_balance >= 500 THEN { ATC++; offline_balance -= 500; RETURN Sign_SE(ATC, amount, UN, merchant_id) }`.
   - Even if the attacker roots the phone or restores an iCloud/Android backup, the Secure Element's fused `ATC` and balance **cannot be rolled back**. Double-spending offline is physically impossible without decapping silicon.

```text
Buyer Card / Phone SE                                     Offline Terminal
         |                                                       |
         |<--- 1. SELECT AID + GET PROCESSING OPTIONS (UN, $5) --|
         |                                                       |
         | [Inside Tamper-Resistant Silicon:]                    |
         |  - Check offline_balance >= $5 (if SE Wallet)         |
         |  - Atomic: ATC = ATC + 1; balance -= $5               |
         |  - Compute TC + CDA_Sig = Sign_Priv(UN, $5, ATC, TC)  |
         |                                                       |
         |---- 2. Cert Chain (Issuer->Card) + TC + CDA_Sig ----->|
         |                                                       |
         |                              [Inside Terminal Kernel:]|
         |                               - Verify Cert -> CA Key |
         |                               - Verify CDA_Sig(UN,$5) |
         |                               - Check Cuckoo DenyList |
         |                               - Fsync Hash-Chained WAL|
         |<--- 3. GREEN LIGHT / OPEN TURNSTILE (< 250ms) --------|
```

---

### Deep Dive 2: Risk-Capped Store-and-Forward (SAF) — Floor Limits, Velocity & Compact Deny-Lists

#### The Bottleneck & Failure Scenario
When Walmart's fiber line is cut during Saturday rush, 90% of shoppers present standard Visa/Mastercard credit/debit cards (not pre-funded SE wallets). Without a live bank connection, how do you stop a fraudster with a maxed-out prepaid debit card from buying `$500` TVs or tapping `$45` sequentially across all 40 checkout lanes?

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Fail-Closed (Decline All Non-SE Cards Offline)** | Zero bad debt. | Catastrophic revenue loss and store gridlock during ISP outages. | High-value luxury/wire transfers (>$1,000). |
| **B. Static Per-Terminal Floor Limit Only** | Trivial to implement. | Vulnerable to multi-lane card hopping (`$45 × 40 lanes = $1,800`) and repeat visits by already-bounced cards. | Single-lane food trucks. |
| **C. Multi-Layer Risk: On-Card EMV Counters + Store-Wide Velocity + Compact Cuckoo Deny-List** | Caps worst-case exposure per card mathematically; blocks known NSF/stolen cards in `< 1ms`; adapts dynamically per MCC. | Requires Store Controller LAN sync and signed delta CRL pipeline. | **Chosen Approach** (Walmart, Airlines, Transit). |

#### Concrete Mechanics
1. **Layer 1 — On-Card EMV Offline Risk Counters (`LCOL`/`UCOL` & `LOTA`/`UOTA`):**
   - Every EMV chip carries issuer-configured offline counters inside its silicon: **Lower/Upper Consecutive Offline Limits** (e.g., max 5 consecutive offline taps) and **Lower/Upper Offline Total Amount** (e.g., max `$150` cumulative offline spend).
   - Once the card crosses its upper limit, the **chip itself refuses** to issue an offline `TC` and forces an `ARQC` (Online Auth Required), automatically stopping an attacker from hopping between *different unrelated offline stores*. Counters reset only when the card completes an online transaction and receives a valid **Issuer Authentication Response (`ARPC`)**.
2. **Layer 2 — Dynamic Floor Limits & Cross-Lane Store Velocity:**
   - Low-margin / high-fraud categories (gift cards, electronics, cash-back) carry a `$0` offline floor limit (strictly online-only). Groceries and transit fares carry dynamic floor limits (e.g., `$50` Walmart groceries, `$35` in-flight).
   - In multi-lane stores, each POS lane checks the **Store Edge Controller** over LAN (`< 5ms`) to enforce per-card store velocity (e.g., max 2 offline txns or `$100` per card per 24h across all 40 lanes).
3. **Layer 3 — Compact Cuckoo Filter Deny-List (Hotlist):**
   - Why **Cuckoo Filter** instead of a classic Bloom Filter? Transit riders routinely pay off NSF debt and must be **removed** from the Deny-List quickly. Standard Bloom Filters do not support deletions; Cuckoo Filters support O(1) lookups, inserts, **and deletes** at ~12 bits/item (`~7.5 MB` for 5M blocked card PAR hashes at `0.1%` false-positive rate).
   - **Critical Safety Rule for False Positives:** A Deny-List hit on a probabilistic filter **never permanently destroys or confiscates a card**; it sets `action = FORCE_ONLINE_AUTH`. If the terminal is completely offline, we also maintain a small exact-match **Recent High-Risk Hash Set** (top 100K active local transit/store offenders, `~1.6 MB`) so legitimate offline riders suffer near-zero false declines while active abusers are stopped cold.

---

### Deep Dive 3: Tamper-Evident Edge Journaling, Durability & Reconnect Thundering Herd Control

#### The Bottleneck & Failure Scenario
Two operational disasters strike during long outages:
1. **Edge Log Tampering & Hardware Death:** During a 36-hour outage, a checkout register holds `$40,000` of un-settled SAF receipts on local flash. If its SSD dies, `$40,000` vanishes forever. Worse, if a rogue insider deletes 10 rows from SQLite before syncing, the merchant loses revenue with zero audit trail.
2. **The Reconnect Thundering Herd:** A regional ISP restores fiber across 500 stores at 2:00 PM. All 20,000 POS lanes simultaneously blast **22,200 TPS** of queued transactions at the cloud, saturating acquirer TPS quotas (`HTTP 429`) and causing live online checkouts nationwide to time out.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Terminal Disk Only + Direct Sync to Acquirer** | Simple topology. | Hardware failure = permanent money loss; reconnect storms crash live online payments. | Prototype only. |
| **B. Hash-Chained Edge WAL + Store LAN Mirror + Kafka Buffer + Priority Token Buckets** | `RPO = 0` on single-POS failure; cryptographic tamper detection; live checkouts 100% insulated from reconnect storms. | Slight extra complexity on Store Edge Controller and cloud priority queues. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Hash-Chained Tamper-Evident Edge Log:**
   - Every offline transaction appended to SQLite receives a strict monotonic `terminal_seq_no` and computes `entry_hmac = HMAC-SHA256(K_term_log, prev_entry_hmac || terminal_seq_no || txn_payload)`, where `K_term_log` is sealed inside the terminal's TPM/SE and shared with the Cloud Sync Gateway.
   - When batches arrive in the cloud, the Gateway verifies both `terminal_seq_no == last_acked_seq + 1` and the chain HMAC. If row `#1042` was deleted or altered on disk, the chain breaks at `#1043`, immediately firing a P0 **Integrity / Tamper Alert** to FinOps.
2. **Two-Tier Edge Durability:**
   - The terminal commits locally (`fsync` SQLite WAL) and immediately replicates the signed record over local store LAN to a UPS-backed **Store Edge Controller** (2-node active-standby). If Lane 7 catches fire during an outage, the Store Controller uploads Lane 7's intact hash chain on reconnect.
3. **Decoupled Ingest vs. Paced Priority Clearing:**
   - Terminals reconnect with **jittered backoff** (`0–120s`) and stream compressed batches to the **Edge Sync Gateway**, which validates signatures and writes straight to **Kafka** (`edge.txn.ingested`). Terminals receive immediate `ACK`s and free disk space without waiting for slow banks.
   - Downstream **Clearing Workers** sit behind **strictly isolated Priority Token Buckets** matched to contracted acquirer TPS limits:

```text
[500K Reconnecting Terminals] --(Jittered Batches)--> [Edge Sync Gateway]
                                                               |
                                                      (Verify HMAC & Seq)
                                                               v
                                                   [Kafka: edge.txn.ingested]
                                                               |
       +----------------------- Priority Isolation ------------+------------+
       |                                                       |            |
       v (Tier 0: Reserved 60%)       v (Tier 1: Elastic 30%)  v (Tier 2: 10%)
[Live Online Checkouts]        [Deferred SAF Drain]     [NSF Debt Retries]
       |                               |                       |
       +---------------+---------------+-----------------------+
                       v
        [Per-Acquirer Token Bucket Limiter]  <-- Never trips PSP 429s!
                       |
                       v
        [Card Networks / Issuing Banks (Visa, MC, Amex)]
```

---

### Deep Dive 4: Conflict Resolution, Deferred NSF Recovery & Double-Entry Accounting

#### The Bottleneck & Failure Scenario
Once offline transactions reach the cloud hours later, three nasty consistency conflicts appear:
1. **Duplicate Delivery:** Both POS Lane 7 (after rebooting) and the Store Edge Controller upload transaction `#1001`—or a `504` timeout triggers a batch retry.
2. **Out-of-Order Pre-Funded Wallet Arrival:** A commuter taps their Apple Pay Express Transit wallet at Station A (offline tunnel, `ATC = 412`) and then at Station B (online surface gate, `ATC = 413`). `ATC = 413` hits the cloud 3 hours before `ATC = 412`.
3. **Deferred NSF Decline:** Six hours after a `$24.99` offline grocery purchase or `$3.50` subway tap, the issuer bank replies `51 Insufficient Funds`. The customer already walked away with the groceries or took the ride!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Immediate Merchant Write-Off on NSF** | Zero retry engineering. | Leaves 50–70% of recoverable revenue on the table; enables repeat freeloading. | Never at scale. |
| **B. Blind Infinite Retries Without Deny-Listing** | Might eventually collect. | Violates Visa/MC Excessive Retry rules (heavy fines); lets rider keep tapping offline for free. | Prohibited by card networks. |
| **C. Idempotent Dedup + ATC Gap Tracking + Smart Debt Recovery + Deny-List Loop + Double-Entry Ledger** | Zero double-debits; collects 60–75% of NSF bounces legally; stops repeat abuse within minutes; audit-clean accounting. | Requires disciplined state machine and ledger provisioning accounts. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Idempotent Deduplication:** Because Kafka partitions by `instrument_token_id` and Postgres enforces `PRIMARY KEY (instrument_token_id, txn_idempotency_key)` + `UNIQUE (terminal_id, terminal_seq_no)`, duplicate uploads from terminal retries or Store Controller failover are silently absorbed as `DUPLICATE` with zero double-charging.
2. **Out-of-Order SE Wallet Reconciliation:** For pre-funded SE wallets, the cloud never rejects `ATC = 413` just because `412` hasn't arrived yet! Because the hardware SE already verified `offline_balance >= 0` sequentially at tap time, the cloud debits `Offline Wallet Escrow` immediately for `413`, records `412` in a **Missing ATC Gap Table**, and closes the gap when Station A reconnects. If a gap stays open > 72h, an ops alert investigates a stuck/dead terminal.
3. **Deferred SAF Decline (NSF) Recovery Loop & Balanced Accounting:**
   - When an issuer declines a deferred SAF transaction (`51 NSF`), we **never** delete the transaction. We transition it to `NSF_DEBT`, immediately publish the card's `PAR` to the **Edge Deny-List** (stopping further offline taps within 5–15 min), and schedule card-network-compliant **Debt Recovery Retries** (e.g., Day +1, Day +3, Day +7 / payday, strictly capped under Visa/MC Transit & Deferred Auth limits).
   - Every state transition writes balanced double-entry journals (`SUM(DR) == SUM(CR)`):

```text
State Machine (SAF Deferred Txn):
  [RECEIVED] -> [CLEARING] --(Approved)--> [SETTLED]
                     |
                  (51 NSF)
                     v
               [NSF_DEBT] -----> Push PAR to Edge Deny-List (< 5 min)
                 |    |          + Schedule Smart Debt Retries (D+1, D+3, D+7)
      (Retry OK /|    |
       Self-Pay) |    +--(14-30d Exhausted)--> [WRITTEN_OFF]
                 v
           [RECOVERED] --------> Emit REMOVE_FROM_DENYLIST delta

Double-Entry Ledger Postings ($25.00 Offline SAF Sale):
  1. On Cloud Ingestion (Provisional Receivable):
       DR Deferred Clearing Receivable        $25.00
         CR Merchant Provisional Payable               $25.00
  2a. If Settled / Recovered (Net of $0.50 fee):
       DR Acquirer Cash Clearing              $24.50
       DR Processing Fee Expense               $0.50
         CR Deferred Clearing Receivable               $25.00
  2b. If Uncollectible after Debt Recovery Exhausted:
       DR Offline Bad Debt Expense            $25.00
         CR Deferred Clearing Receivable               $25.00
```

---

### Deep Dive 5: Clock Skew, Stale Revocations & Key Rotation on Disconnected Devices

#### The Bottleneck & Failure Scenario
Offline devices cannot call NTP. Embedded POS CMOS batteries fail (resetting clocks to `1970-01-01`), or an attacker with physical access turns a terminal clock backward by 6 months to keep using an **expired/compromised CA certificate** or bypass the maximum offline window. Conversely, if a CA or P2PE key rotates while a rural terminal or aircraft is offline for 4 days, a hard cutover bricks every payment terminal in the air.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Trust OS Wall Clock + Single Active Key** | Zero custom time/key code. | Trivial clock-rollback attack; hard key cutovers brick intermittently offline terminals. | Never for offline FinTech. |
| **B. Hardware Monotonic Clock Anchor + Bounded Offline TTL + Overlapping Key Epochs** | Immune to OS clock tampering; caps maximum CRL staleness; seamless zero-downtime key rotation. | Requires signed time attestation on sync and dual-key verification windows. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Anti-Rollback Trusted Time:** Every successful sync returns a cloud-signed `(cloud_utc_t0, signature)`. The terminal snapshots its tamper-resistant hardware monotonic tick counter (`m0`, e.g., TPM/SE monotonic clock that never jumps backward) at that exact moment. While offline, trusted UTC is always `cloud_utc_t0 + (m_now - m0)`.
2. **Staleness Circuit Breaker (`max_offline_ttl`):** Every risk policy specifies a signed `max_offline_ttl` (e.g., 24h transit, 72h retail). If `m_now - m0 > max_offline_ttl`, the terminal's Deny-List is dangerously stale: it automatically **ratchets SAF floor limits down to `$0`** (blocking unbacked credit risk) while optionally continuing to accept **Pre-Funded SE Wallets** (which carry `$0` credit risk).
3. **Overlapping Dual-Key Epochs:** Publish `Key_Epoch_(N+1)` to edge bundles **90 days before** `Key_Epoch_N` expires. Both the Cloud HSM and Edge EMV Kernels accept both keys during the overlap window, ensuring even a terminal disconnected for two weeks transitions cleanly without bricking.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Store Fiber Cut (24-hr WAN Outage)** | Complete checkout halt; massive customer walkouts. | Seamless automatic failover to **Offline Mode** (Pre-Funded SE + Risk-Capped SAF) mirrored to Store Edge Controller; optional secondary **5G/LTE cellular failover** keeps online auth + CRL deltas flowing. |
| **POS Terminal Physical Death / Theft Mid-Outage** | Loss of un-synced offline sales; stolen hardware exposes customer cards. | **Store Edge Controller** retains LAN mirror (`RPO = 0`); stolen terminal holds **only P2PE HSM-encrypted blobs** (zero raw PANs) and TPM-sealed SQLCipher DB; revoke terminal mTLS cert immediately in cloud. |
| **Reconnect Thundering Herd (Regional ISP Recovery)** | 22K+ TPS surge DDoSes PSPs and breaks live online checkouts. | Edge jittered backoff (`0–120s`) + elastic Kafka ingest buffer + **Priority Token Buckets** (Tier-0 Live Auth protected from Tier-1 SAF drain). |
| **Compromised Terminal / Forged Sync Batch** | Attacker injects fake offline approvals to steal merchant payouts. | Mutual TLS hardware cert pinning + per-txn EMV `CDA` signature verification against Issuer CA keys (attacker cannot forge a real card's chip signature!) + hash-chain sequence verification. |
| **Elevated Offline Fraud Wave (Stolen Card Ring)** | Rapid bad-debt spike across offline stores/gates. | **Dynamic Risk Kill Switch:** Control plane pushes an emergency signed policy bundle dropping SAF floor limits from `$50 -> $10 -> $0` for affected BINs/regions while keeping Pre-Funded SE wallets running. |
| **Acquirer / Card Network Outage During SAF Drain** | Deferred clearing retries fail; Kafka lag explodes. | Circuit breaker pauses Tier-1 clearing consumption (preserving messages durably in Kafka for up to 7 days) and fails over to secondary acquirer where supported; alerts FinOps if SAF age approaches card-network presentment deadline (typically 3–7 days). |

### Resiliency & Safety Guardrails
- **Card-Network Presentment Deadline SLA Alerts:** Card networks (Visa/Mastercard) reject deferred clearing messages submitted past their late-presentment window (often 3–7 days) with **merchant liability**. A dedicated watchdog prioritizes aging SAF items (`age > 48h`) ahead of fresh SAF traffic.
- **Dead-Letter Queue (DLQ) for Cryptographic Exceptions:** Transactions failing EMV cryptogram verification or hash-chain validation route to an isolated Security DLQ—never blocking healthy batches on the same Kafka partition—triggering immediate fraud investigation.
- **Zero-Trust P2PE Enclave:** Edge terminals encrypt sensitive EMV card fields immediately inside the PCI-PTS hardware reader using DUKPT (Derived Unique Key Per Transaction) keys. Neither the POS OS, Store Controller, Kafka, nor Clearing Workers ever see plaintext PANs; only the isolated Cloud PCI HSM decrypts at acquirer submission time.

### Observability, Security & Compliance
- **Golden SLIs & P0 Alerts:**
  - *Correctness (P0):* Ledger imbalance (`SUM(DR) != SUM(CR)` must be `0`), duplicate `txn_idempotency_key` charges (`0`), terminal hash-chain sequence gap count (`0`), unresolved SE `ATC` gaps `> 72h`.
  - *Risk & Financial Health:* Offline SAF approval rate, **Deferred NSF Rate** by merchant/BIN (alert if `> 1.5%`), net bad-debt loss vs. budget (`< 0.15%`), and **Oldest Unsynced SAF Age** (`p99 < 4h`, max `< 48h`).
  - *Fleet Freshness:* Percentage of active terminals with Deny-List staleness `< 1h` and clock drift `< 30s`.
- **End-to-End Traceability:** Embed `txn_idempotency_key` in the terminal receipt, Kafka headers, acquirer `merchant_reference`, and T+1 settlement reconciliation files so any customer dispute or NSF recovery traces back to the exact offline tap and hardware `ATC` in seconds.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: What happens if a user pays offline using a Pre-Funded SE Wallet (e.g., Apple Pay Express Transit / UPI Lite) and then smashes or loses their phone before syncing?**
> For **completed transactions**, the merchant already holds the SE's cryptographically signed receipt (`TC` + `CDA_Sig`) and will be paid from the cloud's **Offline Wallet Escrow** account as soon as the merchant terminal reconnects—no data from the lost phone is needed. For the **remaining unspent offline balance** on the dead phone, recovery follows a **Delayed Settlement Hold** (e.g., 7–14 days, matching the max offline presentment window): once the wallet is revoked and all stray offline terminals have synced, `remaining_escrow = initial_load - SUM(settled_se_receipts)` is safely refunded to the user's online account without risking double-refund.

**Q2: How do you stop an NFC "Relay / Wormhole Attack" where an attacker bridges radio signals over 5G from a victim's card in a crowded train to an offline terminal miles away?**
> Offline **CDA** stops cloning, not real-time relaying. Modern EMV contactless kernels defend against relays using **RRP (Relay Resistance Protocol)**: the terminal measures exact round-trip execution time (`RTT`) of a hardware nonce challenge to the chip down to **microseconds**. Because light/5G + proxy processing adds `20–100ms` over a normal `< 5ms` local NFC response, the terminal detects the physical distance anomaly and aborts the offline approval (or demands biometric CVM).

**Q3: In distance-based metro transit ("Tap-In / Tap-Out"), what if the Tap-In gate is offline and the Tap-Out gate is online—so Tap-Out reaches the cloud first?**
> Never compute and charge the final fare immediately on a standalone Tap-Out without a matching Tap-In. Transit systems use a **Journey Aggregation Window** (end-of-day Fare Capping / Aggregation Engine): all taps for a rider (`PAR`) over the service day are buffered and sorted by trusted `terminal_utc_ts` (and `card_atc`). By the 3:00 AM daily fare-capping run, the offline Tap-In gate has synced, both taps pair cleanly into one accurate zone-to-zone fare, and only **one single aggregated daily charge** is sent to the issuer (saving massive per-swipe processing fees too!).

**Q4: If our Cuckoo Filter Deny-List has a 0.1% false-positive rate, won't we wrongly block 1 in 1,000 innocent riders during a subway WAN outage?**
> No—because we treat probabilistic filter hits carefully. First, we maintain a small **exact-match hash table** (`~1.6 MB`) for the top 100K active local offenders (zero false positives). Second, for the broader 5M-entry Cuckoo Filter, a match only triggers **`FORCE_ONLINE_AUTH`**—never a hard card block. On an online gate, it verifies with the bank in 400ms and lets the innocent rider through. On a fully offline gate, operators can configure policy per risk appetite: either fall back to exact-match-only when completely disconnected (prioritizing throughput during outages) or allow a single capped courtesy tap while logging for online reconciliation.

**Q5: How do you prove PCI-DSS compliance when a Walmart POS terminal holds 5,000 offline transactions on local disk for 48 hours?**
> **Scope minimization via validated P2PE (Point-to-Point Encryption).** The card reader's tamper-responsive PCI-PTS hardware encrypts raw PAN/Track/EMV data at the exact millisecond of tap using **DUKPT** (every single transaction derives a unique one-time symmetric key from a base key inside the reader's HSM). The POS application, SQLite database, Store Edge Controller, and Kafka brokers store **only opaque ciphertext** (`p2pe_emv_blob`) plus a non-reversible salted hash (`PAR`) for velocity/deny-list checks. Decryption happens strictly inside a FIPS 140-3 Level 3 Cloud HSM right before acquirer submission.

**Q6: How do you handle an offline transaction that returns a "Card Expired" or "Account Closed" hard decline when synced 12 hours later?**
> Unlike `51 Insufficient Funds` (a soft decline eligible for smart debt recovery), hard declines like `account_closed` or `stolen_card` must **never be retried** (avoiding card-network penalties). First, check whether the card issuer's **Account Updater / Network Token** provides an updated replacement token (common for newly expired cards—which frequently succeeds on deferred clearing!). If genuinely closed/stolen, immediately add the `PAR` to the Deny-List, route the case to fraud analytics (flagging if the card's expiry date should have been rejected offline by the EMV kernel), and post a balanced `Bad Debt Expense` write-off journal.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Strategy (CAP)** | Partitioned edge chooses **Availability (`A`)** via **Dual-Rail Auth**: **Pre-Funded Hardware SE Wallets** (`$0` credit risk) + **Risk-Capped SAF** (bounded merchant credit risk). |
| **Anti-Cloning & Double-Spend** | **EMV CDA** (dynamic signature binding `UN + amount + ATC + TC`) stops cloning; **Hardware Secure Element** monotonic `ATC` + isolated balance makes offline double-spend physically impossible. |
| **SAF Risk Controls** | 3 layers: **On-Card EMV Counters (`LCOL/UCOL`)** + **Dynamic Floor Limits & Store LAN Velocity** + **Compact Cuckoo Filter Deny-List** (`~7.5 MB`, supports add + delete, signed delta sync). |
| **Edge Durability & Tamper Proofing** | **SQLCipher SQLite WAL** (`fsync`) with **HMAC Hash Chain** (`seq_no` + `prev_hmac`) mirrored over LAN to UPS-backed **Store Edge Controller** (`RPO = 0`). |
| **Reconnect Surge Control** | Jittered batch uploads -> **Edge Sync Gateway** -> **Kafka (`edge.txn.ingested`)** -> **Priority Token Buckets** (protects Tier-0 Live Auth from 22K+ TPS Tier-1 SAF drain). |
| **Conflict & NSF Recovery** | Deterministic dedup key `(token_id, sha256(term|seq|token|atc))`; SE `ATC` gap tracker; SAF NSF triggers **immediate Deny-List push** + network-compliant **Smart Debt Retries** -> balanced **Double-Entry Write-Off**. |
| **Time & Key Safety** | **Cloud-Signed Time Attestation + Hardware Monotonic Clock** (immune to OS clock rollback); `max_offline_ttl` ratchets floor limits to `$0`; **90-day overlapping dual-key epochs**. |
| **PCI Security** | Hardware **P2PE (DUKPT)** at NFC reader—zero plaintext PANs on POS disk, Store Controller, or Kafka; decryption strictly inside Cloud FIPS 140-3 HSM. |
