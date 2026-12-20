# Design a Unified Payments Interface (UPI) / Real-Time P2P Transfer System

> **Target Context:** Real-Time Payments (Microsoft, JPMorgan Chase, Amazon, Google)

---

## 1. Problem Overview & Core Architectural Tension

A Unified Payments Interface (UPI) / Real-Time P2P Transfer System—exemplified by India's NPCI UPI rail, Brazil's Pix, and US FedNow/RTP—enables instant, 24/7/365, irrevocable bank-to-bank money transfers using human-readable aliases called **Virtual Payment Addresses (VPAs)** (e.g., `alice@okaxis`). Instead of forcing users to type 16-digit account numbers and routing/IFSC codes, the platform decouples the consumer-facing app (**PSP**, such as Google Pay, Amazon Pay, or PhonePe) from the underlying bank holding the funds, routing payments across an interoperable **4-party federated network** (Payer PSP, Central Switch, Remitter/Issuer Bank, and Beneficiary/Acquirer Bank).

Three core architectural tensions make this system notoriously hard at national scale:

1. **Sub-3-Second Real-Time Finality vs. Heterogeneous 4-Party Asynchronous Networks:** A single transfer traverses 4 to 6 independent institutions—each running wildly different tech stacks, from cloud-native PSPs to 30-year-old bank Core Banking Systems (CBS). Holding synchronous HTTP connections open or running distributed 2PC across 600+ banks fails catastrophically under tail latency.
2. **Zero Double-Debit & Zero Hanging Money vs. Partial Mid-Flight Failures:** Money leaves the Remitter Bank in leg 1 and enters the Beneficiary Bank in leg 2. If the network drops or the Beneficiary CBS times out after the debit already committed, funds enter an ambiguous **hanging (`DEEMED`) state**. Naive retries double-debit the sender; naive reversals risk double-funding if the receiver already got paid.
3. **Extreme Skew (Festival Surges & Mega-Merchant Hot Accounts) vs. Switch Stability:** Festival sales (Diwali, IPL, Black Friday) trigger 10x TPS cliffs, while mega-merchants (`amazon@icici`, `uber@hdfcbank`) funnel thousands of concurrent credits into a single bank account row. Simultaneously, one sluggish Tier-2 bank CBS can exhaust shared switch threads and cascade into a nationwide outage if not strictly isolated.

---

## 2. Requirements & Scope

### Functional Requirements
1. **VPA Registration, Bank Linking & Resolution:** Users register human-readable VPAs (`name@psp`), link multiple bank accounts via mobile-number discovery, and resolve any recipient VPA or QR code into a verified payee name before paying—without exposing raw bank account numbers.
2. **Real-Time Push (`Pay`) & Pull (`Collect`) Transfers:** Support instant P2P and P2M push transfers, plus time-bounded collect requests (e.g., merchant requests ₹1,499 from `alice@okaxis`, expiring in 5 minutes unless Alice approves with her MPIN).
3. **Device-Bound Hardware-Backed 2FA (MPIN):** Authenticate every debit using two independent factors—cryptographic SIM/device binding plus a 4- or 6-digit MPIN encrypted end-to-end so neither the PSP app nor the Central Switch ever sees plaintext credentials.
4. **Asynchronous 4-Party Routing, Status Inquiry & Auto-Reversal:** Route ISO 20022/XML debit and credit legs asynchronously, support real-time status checks (`ReqChkTxn`), and automatically reverse or reconcile hanging transactions.
5. **Multilateral Net Clearing, Settlement & 3-Way Reconciliation:** Aggregate millions of real-time micro-transfers into periodic T+0 / T+1 multilateral net settlement files settled over Central Bank RTGS/Fedwire, paired with automated dispute resolution.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Correctness (Top Priority)** | **Zero double-debits**, **zero lost funds**, strict money conservation across Remitter, Switch, and Beneficiary ledgers; idempotent debit/credit/reversal per `txn_id`. |
| **Consistency Model** | **Strong consistency (ACID)** at Bank CBS ledgers and Switch transaction state machine; **eventual consistency (`< 1s`)** for VPA directory caches and user history feeds. |
| **Latency** | Sync protocol `Ack`: `< 50ms` p99; VPA resolution: `< 150ms` p99; End-to-end `ReqPay` -> `RespPay`: `< 1.5s` p50, `< 3.0s` p99 (hard protocol timeout `30s`). |
| **Availability** | **99.995%** for Central Switch and PSP Switch; **zero planned downtime** (24/7/365, active-active multi-region). |
| **Technical Decline Rate** | Central Switch Technical Decline (TD) `< 0.05%`; end-to-end network TD `< 0.5%` (strictly separated from Business Declines like wrong MPIN or insufficient funds). |
| **Durability & Security** | **RPO = 0** on committed txn and clearing logs; 10-year regulatory retention; FIPS 140-3 HSM custody; mTLS + XML digital signatures; strict data localization. |

### Out of Scope
- Building a retail bank's entire Core Banking System (CBS) from scratch (we design the Bank UPI Switch Adapter and double-entry CBS ledger interface).
- Cross-border SWIFT/FX corridors and credit-card network acquiring (Visa/Mastercard rails).
- Offline/on-device stored-value wallets like UPI Lite (addressed briefly in Interviewer Curveballs).

---

## 3. Back-of-the-Envelope Estimations

Assume national-scale Real-Time Payments (2026 India UPI / global RTP scale): **500M active users**, **600+ participating banks**, and **60+ PSP apps**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Daily Transactions (Avg)** | ~600M P2P/P2M txns / 86,400 s | **~7,000 TPS avg** |
| **Daily Rush Peak** | ~3x avg (evening commute / salary day) | **~21,000 TPS** |
| **Festival / Flash Peak** | ~10x avg (Diwali / Dhanteras / IPL surge) | **~70,000 TPS** |
| **Switch Message Rate (Peak)** | 70K TPS × ~6 XML msgs/txn (Req/Ack/Resp) | **~420,000 msgs/sec** |
| **VPA Resolution QPS** | ~2x txn rate (QR scans + pre-pay checks) | **~14K avg, ~140K peak QPS** |
| **Active VPA Directory RAM** | 800M active VPAs × 250 B | **~200 GB RAM** |
| **In-Flight Txn State RAM** | 70K TPS × 30s max window × 2 KB | **~4.2 GB active hot state** |
| **Daily Audit & Txn Logs** | 600M txns × 4 KB (metadata + signed XML) | **~2.4 TB/day (~875 TB/yr raw)** |
| **5-Year Cold Archive** | 875 TB/yr × ~30% compressed Parquet × 5 | **~1.3 PB (Object Storage)** |
| **Switch Edge Bandwidth** | 420K msgs/sec × 2 KB avg XML payload | **~840 MB/s (~6.7 Gbps)** |

### Architectural Implications
- **Async Request-Ack-Callback Is Mandatory:** Holding synchronous connections open for `70K TPS × 3s` = `210,000+` concurrent blocked threads across 600 banks would exhaust OS sockets and trigger instant cascades when a single bank slows down. Decoupling every hop into fast `Ack` (`< 50ms`) plus asynchronous `Resp` callbacks keeps worker utilization flat.
- **In-Flight State Fits in Fast Distributed Memory:** Even at 70,000 TPS with a 30-second timeout window, active correlation state is only **~4.2 GB**. Keeping hot transaction state in a strongly consistent, low-latency distributed store (e.g., sharded Aerospike/CockroachDB or partitioned in-memory Raft state) enables sub-5ms state transitions before streaming asynchronously to durable clearing/audit logs.
- **Decentralized VPA Caching Absorbs 140K QPS:** At **200 GB** total footprint, the VPA directory fits comfortably in distributed Redis/Aerospike clusters at each PSP handle, preventing lookup traffic from ever hitting legacy bank CBS databases.

---

## 4. Core Entities & Data Model

Ownership is strictly partitioned across three institutional boundaries: the **PSP** owns user identities, device bindings, and its handle's VPA directory; the **Central Switch** owns the global transaction state machine and clearing batches; each **Bank** owns customer account balances and double-entry ledgers.

### Storage Engine Selection
| Workload & Owner | Storage Engine | Justification |
| :--- | :--- | :--- |
| **In-Flight Switch Txn State** *(Central Switch)* | **Sharded Distributed SQL (CockroachDB / Spanner) or Aerospike + Raft** | Strong consistency per `txn_id`, sub-10ms point reads/writes at 420K ops/sec, active-active multi-region durability. |
| **Immutable Txn & Clearing Log** *(Central Switch)* | **Kafka + Partitioned PostgreSQL/TiDB + S3 Iceberg** | Append-only event stream feeds real-time risk, T+0 net settlement batching, and cheap 10-year regulatory XML archival. |
| **VPA Directory & Handle Map** *(PSP & Switch)* | **Sharded PostgreSQL + Redis Cluster** | 200 GB total working set; Redis absorbs 140K QPS reads at `< 5ms` while Postgres serves as durable source of truth. |
| **Bank Account Ledger** *(Issuer & Beneficiary Banks)* | **ACID RDBMS (PostgreSQL / Oracle / Mainframe DB2)** | Strict serializable balance checks (`balance >= amount`), `BIGINT` minor units, unique constraints enforcing idempotent debit/credit. |

### Concrete Schema Outline

```sql
-- 1. VPA Directory (Owned by PSP; sharded by vpa_hash)
CREATE TABLE vpa_directory (
  vpa_hash          CHAR(64)    PRIMARY KEY, -- SHA-256(lowercase(vpa))
  vpa               VARCHAR(96) NOT NULL UNIQUE, -- e.g., "alice@okaxis"
  user_id           UUID        NOT NULL,
  bank_ifsc         VARCHAR(11) NOT NULL,    -- Routing code of linked bank
  account_ref_token VARCHAR(64) NOT NULL,    -- Encrypted/tokenized account ref
  account_type      VARCHAR(16) NOT NULL,    -- SAVINGS|CURRENT|OVERDRAFT|CREDIT
  verified_name     VARCHAR(128) NOT NULL,   -- Official CBS account holder name
  is_merchant       BOOLEAN     DEFAULT FALSE,
  mcc               CHAR(4),                 -- Merchant Category Code (if P2M)
  status            VARCHAR(16) NOT NULL,    -- ACTIVE|FROZEN|DEREGISTERED
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. Central Switch Transaction State Machine (Sharded by txn_id)
CREATE TABLE switch_transactions (
  txn_id              VARCHAR(35) PRIMARY KEY, -- Globally unique UPI TxnId
  rrn                 CHAR(12)    NOT NULL,    -- Retrieval Ref Number (clearing)
  org_txn_id          VARCHAR(35),             -- Populated if REVERSAL/REFUND
  txn_type            VARCHAR(16) NOT NULL,    -- PAY|COLLECT|REVERSAL
  payer_vpa           VARCHAR(96) NOT NULL,
  payee_vpa           VARCHAR(96) NOT NULL,
  payer_psp_id        VARCHAR(16) NOT NULL,
  payee_psp_id        VARCHAR(16) NOT NULL,
  remitter_bank_id    VARCHAR(16) NOT NULL,
  beneficiary_bank_id VARCHAR(16) NOT NULL,
  amount_minor        BIGINT      NOT NULL CHECK (amount_minor > 0),
  currency_code       CHAR(3)     NOT NULL DEFAULT 'INR',
  state               VARCHAR(24) NOT NULL,
  -- INITIATED|DEBIT_SENT|DEBIT_OK|CREDIT_SENT|COMPLETED|DEEMED|
  -- REVERSAL_SENT|REVERSED|FAILED
  debit_resp_code     VARCHAR(8),              -- '00'=OK, 'ZM'=Bad MPIN, '51'=NSF
  credit_resp_code    VARCHAR(8),
  settlement_cycle_id VARCHAR(20),             -- e.g., '20261220_C04'
  expires_at          TIMESTAMPTZ NOT NULL,    -- Hard 30s protocol deadline
  version             INT         NOT NULL DEFAULT 1, -- Optimistic CAS guard
  created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_txn_deemed_cycle ON switch_transactions (settlement_cycle_id, state)
  WHERE state IN ('COMPLETED', 'DEEMED', 'REVERSED');

-- 3. Bank CBS Double-Entry Ledger (Owned by Issuer & Beneficiary Banks)
-- Enforces exactly-once financial effect via UNIQUE(txn_id, leg_type)
CREATE TABLE bank_ledger_entries (
  entry_id        UUID        PRIMARY KEY,
  txn_id          VARCHAR(35) NOT NULL,
  leg_type        VARCHAR(16) NOT NULL,      -- DEBIT|CREDIT|REVERSAL|TOMBSTONE
  account_id      VARCHAR(32) NOT NULL,      -- Customer or NPCI Pool Account
  direction       CHAR(1)     NOT NULL,      -- 'D' (Debit) or 'C' (Credit)
  amount_minor    BIGINT      NOT NULL CHECK (amount_minor >= 0),
  balance_after   BIGINT,                    -- Snapshot for instant statement
  posted_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (txn_id, leg_type, account_id)      -- Blocks duplicate debit/credit!
);

-- 4. Multilateral Net Settlement Table (Central Switch Clearing Engine)
CREATE TABLE settlement_positions (
  settlement_cycle_id VARCHAR(20) NOT NULL,
  bank_id             VARCHAR(16) NOT NULL,
  total_debit_minor   BIGINT      NOT NULL,  -- Outflow owed by bank
  total_credit_minor  BIGINT      NOT NULL,  -- Inflow owed to bank
  net_position_minor  BIGINT      NOT NULL,  -- credit - debit (signed)
  rtgs_status         VARCHAR(16) NOT NULL,  -- COMPUTED|SENT_TO_RTGS|SETTLED
  PRIMARY KEY (settlement_cycle_id, bank_id)
);
```

> **Why `leg_type = 'TOMBSTONE'` exists in `bank_ledger_entries`:** If a `REVERSAL` arrives at the Remitter Bank *before* a delayed original `DEBIT` (network reordering), inserting a zero-amount `TOMBSTONE` row for `(txn_id, 'DEBIT')` guarantees the late `DEBIT` hits the `UNIQUE` constraint and is rejected automatically—preventing money from ever being stolen after a reversal.

---

## 5. API & System Interface Contract

External mobile-to-PSP APIs use HTTPS/JSON with strict device binding, whereas institutional Switch-to-PSP and Switch-to-Bank APIs use an **Asynchronous Request-Ack-Callback ISO 20022 / UPI XML Protocol** over private mTLS leased lines with XML Digital Signatures (`XML-DSig`).

### 1. Client-to-PSP Initiate Payment (Mobile App -> Payer PSP)
```http
POST /v1/upi/pay
Authorization: Bearer <Device-Bound-JWT>
Idempotency-Key: cli_pay_alice_918273645
X-Device-Fingerprint: <Hardware-Keystore-Signed-Nonce>
```
**Request:**
```json
{
  "payer_vpa": "alice@okaxis",
  "payee_vpa": "bob@ybl",
  "amount_minor": 50000,
  "currency": "INR",
  "note": "Dinner split",
  "cred_block": {
    "type": "PIN",
    "sub_type": "MPIN",
    "data_encrypted": "BASE64_HSM_CIPHERTEXT_FROM_CL_SDK..."
  }
}
```
**Response (`202 Accepted`):** Returns `txn_id` immediately; mobile app receives final status via WebSocket/SSE push or short-interval poll (`GET /v1/upi/transactions/{txn_id}`).

### 2. Institutional VPA Validation (`ReqValAdd` -> `Ack` -> `RespValAdd`)
```xml
<upi:ReqValAdd xmlns:upi="http://npci.org/upi/schema/">
  <Head ver="2.0" ts="2026-12-20T12:00:01+05:30" orgId="OKAXIS" msgId="MSG9910"/>
  <Txn id="UPI202612201200019910ABCDEF1234567" type="ValAdd"/>
  <Payee addr="bob@ybl"/>
  <Signature>...</Signature>
</upi:ReqValAdd>
```
*Receiving node verifies XML-DSig and schema, returns synchronous `<Ack api="ReqValAdd" reqMsgId="MSG9910"/>` in `< 50ms`, then POSTs asynchronous `<RespValAdd result="SUCCESS" maskName="BOB SHARMA" ifsc="YESB0000012" accType="SAVINGS"/>` back to the caller's callback URL.*

### 3. Institutional Payment Request (`ReqPay` — Payer PSP -> Switch -> Banks)
```xml
<upi:ReqPay xmlns:upi="http://npci.org/upi/schema/">
  <Head ver="2.0" ts="2026-12-20T12:00:05+05:30" orgId="OKAXIS" msgId="MSG9911"/>
  <Txn id="UPI202612201200059911XYZ7890123456" type="PAY"
       custRef="635412889012" refId="ORDER_441"/>
  <Payer addr="alice@okaxis" seqNum="1" type="PERSON">
    <Ac addrType="ACCOUNT">
      <Detail name="IFSC" value="HDFC0000123"/>
      <Detail name="ACNUM" value="5010099887766"/>
    </Ac>
    <Creds><Cred type="PIN" subType="MPIN">
      <Data code="NPCI" ki="202601">BASE64_HSM_CIPHERTEXT</Data>
    </Cred></Creds>
  </Payer>
  <Payees><Payee addr="bob@ybl" seqNum="1">
    <Amount value="500.00" curr="INR"/>
  </Payee></Payees>
</upi:ReqPay>
```
*Note: The Payer PSP never knows Bob's bank account number! The Central Switch resolves `bob@ybl` via Payee PSP (`ybl`), injects Bob's account details only on the Switch -> Beneficiary Bank `ReqPay(CREDIT)` leg, and strips sensitive credentials before forwarding.*

### 4. Status Check & Auto-Reversal (`ReqChkTxn` & `ReqPay type="REVERSAL"`)
- `ReqChkTxn` carries `orgTxnId` and `orgMsgId` so any participant can query authoritative status after a timeout.
- `ReqPay type="REVERSAL"` carries `orgTxnId` and `custRef` (RRN) so the Remitter Bank reverses a timed-out debit idempotently.

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline design forms a **hub-and-spoke 4-party federated topology**. PSPs talk *only* to the Central Switch (never directly to 600 banks), reducing `O(N × M)` bilateral integrations to `O(N + M)` standardized mTLS pipes.

```text
  [Payer App + CL SDK]                              [Payee App]
          | (HTTPS + Enc MPIN)                           ^ (Push Alert)
          v                                              |
  +-------+--------------+                      +--------+-------------+
  | Payer PSP Switch     |                      | Payee PSP Switch     |
  | (Device Auth, Risk,  |                      | (VPA Dir, Notify,    |
  |  Own VPA Directory)  |                      |  Merchant Webhooks)  |
  +-------+--------------+                      +--------+-------------+
          | (mTLS XML Req/Resp)                          ^
          v                                              |
  +-------+----------------------------------------------+-------------+
  |                  CENTRAL SWITCH (NPCI / RTP HUB)                   |
  | +------------------+  +--------------------+  +------------------+ |
  | | mTLS XML Gateway |->| Stateless Saga     |->| Per-Bank Circuit | |
  | | (DSig + Schema)  |  | Orchestrator       |  | Breaker/Bulkhead | |
  | +------------------+  +---------+----------+  +--------+---------+ |
  |                                 |                      |           |
  |   +--------------+  +-----------+--------+  +----------+-------+   |
  |   | HSM Cluster  |  | Hot Txn State DB   |  | Kafka -> Clearing|   |
  |   | (PIN Zone)   |  | (Cockroach/Aero)   |  | & T+0 Settlement |   |
  |   +--------------+  +--------------------+  +------------------+   |
  +-------------+----------------------------------------+-------------+
                | (1. DEBIT Leg)                         | (2. CREDIT Leg)
                v                                        v
  +-------------+------------+            +--------------+------------+
  | Remitter (Issuer) Bank   |            | Beneficiary Bank          |
  | Switch + HSM + CBS Ledger|            | Switch + Sharded CBS      |
  +--------------------------+            +---------------------------+
```

### Write Path Walkthrough (P2P Transfer: `alice@okaxis` -> `bob@ybl` for ₹500)
1. **VPA Lookup & Intent:** Alice types `bob@ybl`. Payer PSP (`okaxis`) routes `ReqValAdd` through the Central Switch to Payee PSP (`ybl`), which checks its Redis VPA cache and replies with `RespValAdd` (`BOB SHARMA`, verified). Alice confirms ₹500.
2. **Secure MPIN Capture:** The tamper-resistant **Common Library (CL) SDK** on Alice's phone captures her 6-digit MPIN inside an OS-protected view, encrypts `(MPIN + txnId + amount + deviceId)` with the NPCI/Issuer HSM public key, and returns an opaque `cred_block` to the Payer PSP app.
3. **Initiation & Switch Intake:** Payer PSP validates Alice's device binding and velocity limits, generates a unique `txn_id`, and sends `ReqPay` to the Central Switch. The Switch verifies the XML signature, checks deduplication on `txn_id`, persists state `INITIATED`, and returns synchronous `<Ack>` in `< 50ms`.
4. **Account Resolution & Debit Leg:** The Switch resolves `bob@ybl`'s underlying bank (`YESB`) via Payee PSP (or cached Central Mapper), transitions state to `DEBIT_SENT`, and dispatches `ReqPay(DEBIT)` with the HSM-translated `cred_block` to Alice's **Remitter Bank (`HDFC`)**.
5. **Issuer Auth & Atomic Debit:** Remitter Bank's HSM decrypts the MPIN inside hardware, validates it against Alice's PIN offset, and executes a local ACID transaction in CBS: checks balance `>= ₹500`, debits Alice's account, credits the bank's `NPCI_CLEARING_POOL` GL account, records `(txn_id, 'DEBIT')`, and sends `RespPay(DEBIT, code='00')` to the Switch.
6. **Credit Leg:** Switch atomically transitions `DEBIT_OK -> CREDIT_SENT` and dispatches `ReqPay(CREDIT)` (containing Bob's account ref, never Alice's MPIN) to **Beneficiary Bank (`YESB`)**. Beneficiary Bank debits its `NPCI_CLEARING_POOL`, credits Bob's account idempotently on `(txn_id, 'CREDIT')`, and returns `RespPay(CREDIT, code='00')`.
7. **Finalization & Notifications:** Switch transitions state to `COMPLETED`, emits the event to Kafka for the current **T+0 Settlement Cycle**, and pushes `RespPay(FINAL)` concurrently to **Payer PSP** (Alice sees green tick) and **Payee PSP** (Bob gets push notification/soundbox alert)—all within **1.2–2.0 seconds**.

### Read Path Walkthrough (Balance Check / Txn Status / VPA Validation)
1. **VPA Validation (`ReqValAdd`):** Served directly from Payee PSP's **Redis Cluster** (`< 150ms` end-to-end) without ever touching the Beneficiary Bank's CBS.
2. **Transaction Status Inquiry (`ReqChkTxn`):** If Alice's mobile network drops before receiving the push notification, Payer PSP sends `ReqChkTxn(orgTxnId)` to the Central Switch. The Switch reads directly from its **Hot Txn State DB** (if `< 30 min` old) or Partitioned Txn Store and replies immediately with the authoritative state (`COMPLETED`, `FAILED`, `DEEMED`, or `REVERSED`).

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline architecture handles smooth sunny-day traffic effortlessly. Real-world payment rails break when latency spikes, messages reorder, credentials come under attack, or banks hang mid-flight. Let's dissect the **five hardest engineering challenges** and build concrete solutions.

---

### Deep Dive 1: Asynchronous Request-Ack-Callback Protocol & 4-Party Saga State Machine

#### The Bottleneck & Failure Scenario
In a synchronous RPC design (`Payer PSP -> Switch -> Issuer -> Beneficiary`), a single payment pins threads, memory buffers, and TCP connections across 5 hops for 1.5–15 seconds. At **70,000 TPS** during Diwali, even a 3-second average latency pins **210,000+ active sockets**; if one bank stalls for 20 seconds, every upstream thread pool saturates and collapses the entire national switch. Conversely, distributed 2PC (XA Prepare/Commit) is dead on arrival because external banks will never hold account row locks open across WAN boundaries waiting on a remote bank's commit.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous Blocking HTTP/gRPC** | Simple linear request/response code. | Thread/socket exhaustion under slow banks; catastrophic cascading failure at 70K TPS. | Internal low-scale microservices (<500 TPS). |
| **B. Distributed 2PC (XA Prepare/Commit)** | Atomic debit + credit in theory. | Coordinator failure leaves customer accounts locked indefinitely; unsupported by heterogeneous bank CBS. | Never for inter-bank federated rails. |
| **C. Async Request-Ack-Callback Saga + Distributed Correlation Store** | Zero blocked threads across network hops; horizontal stateless scaling; handles slow banks via strict hop deadlines. | Requires explicit correlation routing (`txn_id`/`msg_id`), monotonic state machine, and compensation logic. | **Chosen Approach** (NPCI UPI, Pix, FedNow standard). |

#### Concrete Mechanics
1. **Decoupled Transport + Immediate `Ack`:** Every participant exposes two sets of endpoints: inbound `Req*` and inbound `Resp*`. When Node A sends `ReqPay` to Node B, Node B validates the XML-DSig + schema, enqueues the message onto its local durable bus (or writes hot state), and immediately replies `<Ack/>` in `< 50ms`, closing/releasing the worker thread.
2. **Stateless Correlation Across Switch Fleet:** Any stateless Switch node can receive `RespPay(DEBIT)`—not necessarily the node that sent `ReqPay(DEBIT)`. Each Switch node looks up `txn_id` in the **Hot Txn State DB**, executes an optimistic Compare-And-Swap (`UPDATE ... SET state='DEBIT_OK', version=version+1 WHERE txn_id=$1 AND state='DEBIT_SENT' AND version=$2`), and fires the next leg (`ReqPay(CREDIT)`).
3. **Hop-Level Watchdog Timers:** Rather than one coarse 30s timeout, the Switch schedules deterministic time-wheel timers per leg: `T_debit = 10s`, `T_credit = 10s`, `T_total = 30s`. If a timer fires before the corresponding `RespPay` arrives, the watchdog atomically transitions the state via CAS (`DEBIT_SENT -> REVERSAL_SENT` or `CREDIT_SENT -> DEEMED`)—preventing any race with a late-arriving callback.

```text
Payer PSP         Central Switch        Remitter Bank      Beneficiary Bank
    |                    |                    |                    |
    |--ReqPay(txn1)----->|                    |                    |
    |<----Ack (20ms)-----|                    |                    |
    |                    |--ReqPay(DEBIT)---->|                    |
    |                    |<----Ack (20ms)-----|                    |
    |                    |                    |--[HSM + CBS Debit] |
    |                    |<--RespPay(DEBIT)---|                    |
    |                    |-----Ack (20ms)---->|                    |
    |                    |                    |                    |
    |                    |--ReqPay(CREDIT)------------------------>|
    |                    |<------------------Ack (20ms)------------|
    |                    |                    |   [CBS Credit]-----|
    |                    |<--RespPay(CREDIT)-----------------------|
    |                    |------------------Ack (20ms)------------>|
    |<--RespPay(FINAL)---|                    |                    |
    |-----Ack (20ms)---->|                    |                    |
```

---

### Deep Dive 2: VPA Directory Resolution & Decentralized Handle-Based Routing

#### The Bottleneck & Failure Scenario
Before money moves, **140,000 QPS** of VPA resolutions (`bob@ybl`, `merchant123@icici`) and mobile-number lookups (`9876543210` -> default VPA) must return the verified payee name and routing coordinates in `< 150ms`. Putting all 800M VPAs and bank account mappings into a single centralized database at the Switch creates a massive single point of failure, slows down PSP onboarding/updates, and increases regulatory blast radius. Worse, if the Payer PSP receives Bob's raw bank account number during resolution, compromised merchant/PSP apps could harvest national banking PII.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Central Global VPA DB at Switch** | Single-hop resolution (`< 20ms`). | Massive write amplification across 60 PSPs; stale data when users unlink accounts at PSP; single blast radius for PII. | Small closed-loop wallets (Venmo/Cash App). |
| **B. Broadcast Fan-Out to All PSPs** | No routing table needed. | `O(60)` amplification per lookup -> 8.4M internal QPS; instant collapse. | Never. |
| **C. Handle-Sharded Decentralized PSP Directories + Central Numeric Mapper + Switch Privacy Proxy** | Linear scale by PSP handle (`@ybl`, `@okaxis`); PSPs own live account links; Payer PSP never sees raw Payee account number. | Extra network hop (`Switch -> Payee PSP`) on cache miss (~30ms). | **Chosen Approach** (Open federated UPI/Pix model). |

#### Concrete Mechanics
1. **DNS-Style Handle Routing:** Every VPA has the form `<local_part>@<handle>`. The Central Switch keeps a tiny, fully in-memory **Handle Routing Table** (60–150 handles, `< 1 MB`) mapping `@ybl -> Yes Bank / PhonePe PSP`, `@okaxis -> Axis / GPay PSP`, `@apl -> Amazon Pay PSP`. Routing `ReqValAdd` is an `O(1)` lookup.
2. **Switch-Side Short-TTL Cache & Privacy Masking:** When `Payee PSP` responds with `RespValAdd`, it includes Bob's `verified_name` plus encrypted/internal `IFSC + account_ref`. The **Central Switch strips the raw account number** before forwarding `RespValAdd` to the Payer PSP—returning only `verified_name` and `merchant_flag`—while caching the full `(vpa -> routing_details)` mapping inside the Switch's Redis cluster for `60–300s` (with active invalidation webhooks when a user changes their default bank account).
3. **Central UPI Number Mapper (Phone Number Portability):** To support paying a phone number (`9876543210`) regardless of which PSP the recipient prefers, the Switch maintains a lightweight **Central Numeric Mapper** (`hash(phone) -> active_vpa`), enabling instant cross-PSP interoperability without duplicating full bank metadata.

---

### Deep Dive 3: Hardware-Backed MPIN Authentication & Zero-Trust Device Binding

#### The Bottleneck & Failure Scenario
UPI payments are **instant and irrevocable**—there is no 60-day credit card chargeback safety net. Furthermore, the user interacts with a third-party PSP app (Google Pay, Amazon Pay) while their money sits in a completely different institution (HDFC/JPMorgan). If the PSP app could read Alice's plaintext MPIN—or if a phishing site could replay a captured login token from another phone—fraud would destroy public trust in the rail overnight.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. App-Collected PIN + SMS OTP** | Familiar web banking UX. | PSP app sees plaintext PIN; SMS OTP adds 8–15s latency and is vulnerable to SIM-swap / OTP interception. | Legacy NEFT/ACH web portals. |
| **B. PSP-Encrypted PIN (PSP Holds Key)** | Fast; easy SDK integration. | Breaks zero-trust: a compromised PSP server can decrypt customer banking PINs across all banks. | Closed-loop single-bank apps only. |
| **C. Tamper-Resistant Common Library (CL) SDK + Issuer HSM Public-Key Envelope + Outbound SIM Binding** | Zero-trust: neither PSP app nor Switch sees plaintext MPIN; `< 50ms` HSM verify; cryptographically binds device + SIM + txn. | Strict SDK certification, anti-tamper obfuscation, and HSM key rotation hygiene required. | **Chosen Approach** (NPCI UPI gold standard). |

#### Concrete Mechanics
1. **Factor 1 — Outbound Silent SIM/Device Binding:** During onboarding, the app never relies on an inbound SMS OTP (easily forwarded by malware). Instead, the device sends an **outbound signed SMS** containing a server-issued challenge directly from the user's SIM to the PSP's SMS gateway. The PSP verifies the carrier-authenticated source MSISDN matches the challenge, binds `(user_id, sim_iccid, device_id, hardware_keystore_pubkey)`, and rejects any payment if the SIM is removed or cloned.
2. **Factor 2 — Isolated Common Library (CL) SDK & HSM Translation:** Every PSP app embeds a regulator-signed **Common Library (CL)** binary. When Alice enters her MPIN, the CL renders an OS-isolated screen (`FLAG_SECURE`, blocking screenshots/accessibility overlays), concatenates `(MPIN | txn_id | amount | timestamp | device_id)`, and encrypts it using **asymmetric public-key cryptography** (RSA-OAEP / ECDH + AES-GCM) under the Switch/Issuer HSM public key.
3. **Zero-Plaintext Verification & Anti-Replay:** The opaque `cred_block` travels through Payer PSP -> Central Switch -> Issuer Bank. Inside the **Issuer Bank's FIPS 140-3 HSM**, the ciphertext is decrypted strictly in tamper-proof hardware, `txn_id` and `amount` are verified against the XML payload (stopping parameter-tampering attacks where a malicious PSP swaps ₹500 to ₹50,000!), and the MPIN is checked against the bank's stored PIN offset.

```text
[Alice's Phone: CL SDK]  (1) Isolated PIN pad; binds MPIN+txnId+amt+devId
         |                   Encrypts w/ HSM PubKey -> Opaque CredBlock
         v
[Payer PSP Server]       (2) Verifies Device-Bound JWT; CANNOT decrypt PIN!
         |                   Forwards CredBlock inside signed ReqPay XML
         v
[Central Switch HSM]     (3) Verifies XML-DSig; translates PIN zone in HSM
         |                   (never exposes plaintext PIN to app memory)
         v
[Issuer Bank HSM + CBS]  (4) Decrypts in FIPS 140-3 HSM; checks txnId+amt
                             matches XML; verifies PIN -> Atomic Debit!
```

---

### Deep Dive 4: Hanging Transactions, `DEEMED` Approved State, Auto-Reversal & T+0/T+1 Reconciliation

#### The Bottleneck & Failure Scenario
The single most dreaded customer experience in real-time payments is: *"₹10,000 was debited from my bank, but the merchant never received it."* In a 4-party async system, two distinct mid-flight crashes cause hanging transactions:
1. **Debit Ambiguity:** Switch sends `ReqPay(DEBIT)` to Remitter Bank, and `T_debit (10s)` expires with no `RespPay`. Did the Remitter Bank debit Alice or drop the packet?
2. **Credit Ambiguity (The Hardest Case):** Remitter Bank confirmed `DEBIT_OK`. Switch sends `ReqPay(CREDIT)` to Beneficiary Bank, and `T_credit (10s)` expires with no `RespPay`. Did Bob get credited?

If the Switch blindly reverses Alice on Credit Ambiguity, and Bob *did* actually get credited (and already handed Alice an iPhone at a store!), the Beneficiary Bank loses ₹10,000. Conversely, if the Switch leaves the transaction stuck forever, Alice's money vanishes.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Fail & Leave for Manual Customer Support Tickets** | Simple switch logic. | Millions of angry tickets/week; violates RBI/regulatory T+1 auto-reversal mandates (daily financial penalties). | Unacceptable at scale. |
| **B. Blind Auto-Reversal on Credit Timeout** | Instant refund to sender. | Catastrophic double-funding risk if Beneficiary CBS actually committed the credit (merchant & bank lose money). | Never for irrevocable RTP rails. |
| **C. Immediate Reversal on Debit Timeout + `DEEMED` Approved Policy on Credit Timeout + T+0/T+1 Automated Recon** | Protects banks from double-funding; guarantees sender either completes or auto-reverses by T+1; legally clear liability rules. | Requires `DEEMED` clearing state, periodic `ReqChkTxn` sweeps, and automated UDIR credit adjustment. | **Chosen Approach** (NPCI UPI / RTP standard). |

#### Concrete Mechanics
1. **Handling Debit Timeout (Safe Reversal + Tombstone):** When `T_debit` expires in `DEBIT_SENT`, the Switch immediately transitions to `REVERSAL_SENT`, tells Payer PSP `FAILED`, and fires `ReqPay(REVERSAL, orgTxnId)` to the Remitter Bank (retrying asynchronously until ACKed). At the Remitter Bank:
   - If the original `DEBIT` had committed -> bank posts a compensating `REVERSAL` credit immediately.
   - If the original `DEBIT` never arrived -> bank inserts a `(txn_id, 'DEBIT', 'TOMBSTONE')` row so any delayed duplicate `DEBIT` packet arriving 20 seconds later is atomically rejected.
2. **Handling Credit Timeout (`DEEMED` Approved State):** When `T_credit` expires in `CREDIT_SENT` (after debit succeeded), the Switch transitions the transaction to **`DEEMED`** (provisionally approved for clearing!) and marks the Remitter Bank's funds as owed to the Beneficiary Bank in the T+0 clearing batch.
   - A background **Status Inquiry Worker** polls the Beneficiary Bank via `ReqChkTxn(orgTxnId)` at `+30s, +2m, +10m`.
   - If Beneficiary confirms `CREDIT_OK` -> state settles cleanly as `COMPLETED`.
   - If Beneficiary confirms `CREDIT_FAILED` (never credited Bob) -> Beneficiary Bank (or Switch UDIR engine) automatically triggers a **Credit Adjustment / Auto-Reversal** in the next T+0 settlement cycle (strictly within T+1; regulators levy statutory per-day penalties to the lagging bank for delays beyond T+1!).
3. **Multilateral Net Settlement (T+0 Cycles):** Instead of hitting Central Bank RTGS 70,000 times/sec, the Switch runs **6 to 10 clearing cycles per day (T+0)**. At cycle cutoff, the Clearing Engine sums every `COMPLETED` and `DEEMED` transaction per bank to compute a single signed **Net Position** (`total_credit - total_debit`). Only the net deltas are settled across banks' Central Bank reserve accounts via RTGS, followed by automated **3-Way Reconciliation** (Switch Clearing File vs. Remitter CBS vs. Beneficiary CBS) to catch any single-paisa drift.

```text
                      +-------------+
                      |  INITIATED  |
                      +------+------+
                             | ReqPay(DEBIT)
                             v
                    +--------+--------+
      +-------------+   DEBIT_SENT    +-------------+
      | (Decline)   +--------+--------+  (Timeout)  |
      v                      |                      v
  +---+----+            (DEBIT_OK)          +-------+-------+
  | FAILED |                 |              | REVERSAL_SENT |
  +--------+                 v              +-------+-------+
                    +--------+--------+             | (Reversal Ack/
      +-------------+   CREDIT_SENT   +-------+     |  Tombstone)
      | (Decline)   +--------+--------+       |     v
      |                      |            (Timeout) +----------+
      v                 (CREDIT_OK)           |     | REVERSED |
  [Trigger Reversal          |                v     +----------+
   to Remitter Bank]         v          +-----+----+
                       +-----+-----+    |  DEEMED  |--(ReqChkTxn/T+1)->
                       | COMPLETED |    +----------+  COMPLETED or
                       +-----------+                  AUTO-REVERSED
```

---

### Deep Dive 5: Hot Merchant Accounts, Slow Bank CBS Isolation & Festival Surge Protection

#### The Bottleneck & Failure Scenario
During a Diwali flash sale or IPL ticket drop, two brutal skew patterns emerge simultaneously:
1. **Mega-Merchant Hot Row Contention:** 15,000 buyers per second pay `amazon@icici` or `irctc@sbi`. Inside the Beneficiary Bank's CBS, every credit tries to lock the **exact same database row** (`UPDATE accounts SET balance = balance + amt WHERE acct_id = 'AMAZON_POOL'`). Row-level mutex contention caps throughput at ~300–500 TPS per row, causing credit queues to back up, triggering massive `DEEMED` timeouts, and stalling the entire bank.
2. **Noisy-Neighbor Bank Cascade:** Suppose Bank Z (a small regional bank with 2% market share) suffers a CBS database lockup, spiking latency from 200ms to 15s. If the Central Switch shares outbound HTTP pools or worker threads across all 600 banks, Bank Z quickly consumes 100% of Switch resources—taking down HDFC, Chase, and SBI alongside it.

#### Trade-Off Matrix (Hot Merchant Contention at Beneficiary Bank)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct `UPDATE` on Single Merchant Account Row** | Instant real-time master balance. | Serializes on 1 DB row lock (~400 TPS ceiling); causes `CREDIT` timeouts during flash sales. | Normal P2P retail accounts. |
| **B. Pure Async Queue (Ack Before Durability)** | Infinite intake speed. | Risk of lost credits on crash; violates ACID receipt guarantee before `RespPay(CREDIT)`. | Never in banking. |
| **C. Append-Only Sharded Credit Ledger + Periodic Balance Sweep** | Lock-free `INSERT`s scale to 50K+ TPS per merchant; ACID durable on every credit; zero double-credit via `UNIQUE(txn_id)`. | Master spendable balance lags by 1–5 seconds (acceptable since merchants settle in T+0/T+1 batches!). | **Chosen Approach** (Beneficiary CBS for mega-merchants). |

#### Concrete Mechanics
1. **Lock-Free Merchant Credit Intake:** Flag high-volume P2M merchant accounts (`is_hot_merchant = TRUE`) at the Beneficiary Bank Switch. Instead of updating the master `accounts.balance` row synchronously, each `ReqPay(CREDIT)` performs an ACID `INSERT` into a hash-partitioned **`merchant_credit_staging`** table (`(merchant_id, shard_0..63, txn_id, amount)` with `UNIQUE(txn_id)`). A background **Balance Sweeper** locks one shard at a time every 2 seconds, sums new rows, and performs a single bulk `UPDATE` to the master merchant balance—eliminating row contention by 1,000x while keeping every individual credit durably committed before returning `RespPay(CREDIT)`.
2. **Per-Bank Bulkheads & Adaptive Circuit Breakers at Central Switch:** Every participating bank (`bank_id`) is isolated inside its own **Bulkhead** (dedicated mTLS connection pool, bounded in-flight semaphore, and token-bucket rate limiter tuned to that bank's certified TPS capacity).
   - A sliding 30-second health monitor computes each bank's **Technical Decline (TD) %** and **p99 latency**.
   - If Bank Z crosses `TD > 15%` or `p99 > 6s`, its **Circuit Breaker** transitions to `OPEN` (or `SOFT_THROTTLED`, shedding 80% of load while probing 20% in `HALF_OPEN`), immediately returning `U91: Bank Temporarily Unavailable` in `< 5ms` so threads never stall.
   - **Proactive Bank Health Broadcast:** The Central Switch streams a real-time **Bank Health Scoreboard** (`GREEN | YELLOW | RED`) every 10 seconds to all 60 PSPs. When HDFC is `RED`, Google Pay/Amazon Pay immediately display *"HDFC Bank is experiencing high downtime—select your backup account"* *before* Alice enters her MPIN—cutting wasted traffic by >70% during bank outages!

```text
                    [Central Switch Orchestrator]
                                  |
        +-------------------------+-------------------------+
        | (Bulkhead: Bank A)      | (Bulkhead: Bank B)      | (Bulkhead: Z)
        v                         v                         v
 [Pool A: 20K TPS]         [Pool B: 15K TPS]         [Pool Z: CIRCUIT OPEN!]
 [Health: GREEN  ]         [Health: GREEN  ]         [Fast-fail U91 (<5ms) ]
        |                         |                  +-> Broadcast RED
        v                         v
 [Bank A CBS]              [Bank B: Hot Merchant]
 (Standard P2P)             +-> Append to Sharded Staging Ledger (0..63)
                            +-> Async 2s Sweeper -> Master Merchant Balance
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Central Switch Region Blackout** | National payment freeze; in-flight txns orphaned mid-saga. | **Active-Active Multi-Region Switch** with synchronous regional replication (`RPO = 0`) on Hot Txn State DB. DNS/BGP drains traffic in `< 5s`; surviving regions assume watchdog timers for in-flight `DEBIT_SENT`/`CREDIT_SENT` txns and complete or reverse them cleanly. |
| **Issuer / Beneficiary Bank CBS Outage** | Switch threads stall; users see hanging debits and timeouts. | Per-bank Bulkhead + Circuit Breaker trips within 30s; Switch broadcasts `RED` Bank Health status to PSPs to steer users to secondary bank accounts; existing in-flight txns resolve cleanly via Reversal or `DEEMED` T+0/T+1 recon. |
| **Duplicate `ReqPay` / Network Replay** | Customer debited twice for the same coffee. | Central Switch enforces `PRIMARY KEY (txn_id)`; Bank CBS enforces `UNIQUE (txn_id, leg_type)`. Duplicate `ReqPay` returns the cached original `RespPay` without touching balances. |
| **HSM Cluster Degradation / Key Rotation** | MPIN decryption stalls; 100% debit failure across rail. | Active-active dual-vendor HSM clusters across AZs with pre-warmed asymmetric key pairs; **dual-key overlap windows** (publish `ki=202602` 7 days before retiring `ki=202601` so cached CL SDKs never fail mid-rotation). |
| **Settlement Mismatch / Unresolved `DEEMED`** | Banks out of balance at end-of-day RTGS close. | Automated **T+0 / T+1 3-Way Reconciliation** matches Switch Clearing File vs. Remitter CBS vs. Beneficiary CBS on `(txn_id, rrn, amount)`. Unmatched rows enter the **UDIR Auto-Adjustment Queue** with automated FinOps paging above threshold. |

### Resiliency & Safety Guardrails
- **Strict Priority Lanes (Traffic Shaping):** During festival peaks, shed non-critical APIs first: degrade `Balance Inquiry` and `Transaction History` (`ReqBalEnq`, `ReqListAcc`) before ever shedding live `ReqPay` debit/credit legs.
- **Velocity & Anomaly Kill Switches:** Enforce multi-tier caps (e.g., per-txn ₹1L cap, 24h cooling period with ₹5K cap for newly bound devices/new VPA registrations, and per-PSP spike circuit breakers) to contain compromised apps or SIM-swap rings within seconds.
- **Idempotent Pre-Emptive Reversal Tombstones:** Always write a tombstone on early reversals so delayed packets from a partitioned bank link can never execute a ghost debit minutes later.

### Observability, Security & Compliance
- **Golden SLIs & Dashboards:**
  - *Correctness (P0 Page):* Conservation-of-money invariant (`SUM(net_position_minor) across all banks == 0` for every settlement cycle), duplicate debit count (`0`), unresolved `DEEMED` age (`> 24h` = P0).
  - *Decline Separation:* Strictly separate **Business Declines (BD)** (wrong MPIN `ZM`, insufficient funds `51`, exceeded daily limit) from **Technical Declines (TD)** (`U91` timeout, `91` CBS unreachable, `U30` debit fail). Alert aggressively on TD per bank/PSP (`> 0.5%`).
  - *Latency:* Hop-by-hop breakdown (`T_psp_to_switch`, `T_switch_internal`, `T_remitter_bank`, `T_beneficiary_bank`) correlated end-to-end by `txn_id` and `rrn`.
- **Zero-Trust Security & Audit:** Mutual TLS (mTLS) over dedicated private MPLS/leased lines between Switch and every Bank/PSP; XML-DSig non-repudiation on every message; zero PII or MPIN in application logs; immutable 10-year WORM archive of signed XML envelopes for legal/regulatory audits.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why settle inter-bank funds in periodic T+0 Multilateral Net Settlement batches instead of settling every ₹50 transfer immediately on Central Bank RTGS?**
> Central Bank RTGS systems (like RBI RTGS or Fedwire) are designed for high-value, low-TPS inter-bank liquidity transfers (~100–500 TPS), not 70,000 TPS of ₹50 coffee payments—and gross real-time settlement forces banks to park massive idle liquidity buffers. Multilateral Netting collapses 60M transactions between 600 banks into just **600 net reserve adjustments per cycle**, cutting liquidity requirements by >95% while keeping consumer finality instant (backed by bank collateral pools at the Central Bank).

**Q2: What if a network glitch delays `ReqPay(DEBIT)` by 15 seconds, so the Switch's `ReqPay(REVERSAL)` reaches the Remitter Bank *before* the original debit?**
> Without protection, the bank ignores the reversal ("txn not found"), and 3 seconds later the delayed `DEBIT` arrives and deducts money from a failed transaction! We solve this with **Pre-Emptive Tombstones**: when a `REVERSAL` arrives for an unknown `txn_id`, the Remitter Bank atomically inserts a zero-amount row `(txn_id, 'DEBIT', 'TOMBSTONE')` into `bank_ledger_entries`. When the late `DEBIT` arrives, its `INSERT` violates `UNIQUE(txn_id, leg_type)` and is cleanly rejected.

**Q3: How would you design UPI Lite / Small-Value Transfers (< ₹500) to offload 50% of micro-payments from fragile bank CBS systems?**
> Introduce a **bank-hosted low-value escrow/on-device wallet** (`UPI Lite`) funded via a single standard online UPI top-up (e.g., ₹2,000 once a week). Subsequent ₹20–₹200 payments bypass MPIN entry and bypass the Remitter Bank's heavy core retail CBS ledger entirely—deducting directly from a lightweight, cloud-native **UPI Lite Edge Ledger** at the Remitter Bank (or signed on-device balance) and settling in bulk batches. This cuts CBS write TPS by ~50% and drops sub-₹500 latency below 500ms.

**Q4: How do you secure Pull Payments (`Collect` requests) against rampant social-engineering scams where fraudsters send fake "Click here & enter MPIN to receive ₹5,000" requests?**
> Enforce four architectural guardrails: (1) strict **Collect amount caps** (e.g., ₹2,000 for P2P, higher only for verified KYC merchants), (2) mandatory **verified merchant badges + explicit UI warning** (*"Entering MPIN ALWAYS DEBITS your account—never enter PIN to receive money"*), (3) **short TTL expiry** (`<= 5–15 min`) with spam rate limits per sender VPA, and (4) real-time **fraud graph scoring** blocking newly created VPAs issuing high-velocity collect blasts to unrelated users.

**Q5: How do you prevent real-time fraud and "mule account" cash-out rings when transfers are instant and irrevocable?**
> Because money can hop across 5 mule accounts in 10 seconds, batch next-day fraud models are useless. Embed an **inline low-latency Risk Engine (`< 30ms` budget)** at both the PSP and Central Switch scoring device anomalies, impossible travel, recipient VPA reputation, and real-time graph velocity (e.g., fan-in of 20 unrelated senders to a brand-new account). Suspicious transactions trigger **step-up cooling delays** (holding credit settlement or blocking >₹5K for 24h on new device bindings) and real-time shared blacklists across all 600 banks.

**Q6: What happens if a Beneficiary Bank accepts `ReqPay(CREDIT)` and credits Bob, but crashes *before* sending `RespPay(CREDIT)` back to the Switch?**
> After `T_credit (10s)`, the Switch marks the transaction **`DEEMED`** (not `REVERSED`), so Alice's debit stands and Beneficiary Bank is credited in the T+0 clearing cycle. When the Beneficiary Bank restarts, either the Switch's `ReqChkTxn` poll or the bank's own T+0 clearing file ingestion detects the `DEEMED` `txn_id`, matches it against Bob's committed `bank_ledger_entries` row, and reconciles it to `COMPLETED`—zero double-credit, zero double-debit, and zero lost money.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Topology** | **4-Party Hub-and-Spoke** (Payer PSP <-> Central Switch <-> Remitter/Beneficiary Banks <-> Payee PSP); reduces `O(N×M)` to `O(N+M)` mTLS links. |
| **Wire Protocol** | **Async Request-Ack-Callback ISO 20022/XML** (`< 50ms` sync `Ack` + async `RespPay`); zero blocked sockets across 600 heterogeneous banks. |
| **State & Sharding** | Central Switch: **Hot Txn State DB sharded by `txn_id`** + Kafka clearing log; Bank CBS: **ACID Double-Entry** with `UNIQUE(txn_id, leg_type)`. |
| **VPA Directory** | **Decentralized handle-sharded PSP directories** (`@ybl`, `@okaxis`) in Redis (200 GB RAM, 140K QPS) + Central Numeric Mapper + Switch account masking. |
| **Zero-Trust Auth** | **Outbound SIM/Device Binding + Tamper-Resistant CL SDK** encrypting `(MPIN+txnId+amt)` under HSM public key; plaintext PIN decrypted *only* inside Issuer HSM. |
| **Hanging Txns** | Debit timeout -> immediate **`REVERSAL` + Pre-Emptive Tombstone**; Credit timeout -> **`DEEMED` Approved** + `ReqChkTxn` sweep + T+1 UDIR Auto-Reversal. |
| **Clearing & Recon** | **T+0 Multilateral Net Settlement** (6–10 daily RTGS cycles; `SUM(net) == 0`) + automated **3-Way Reconciliation** (Switch vs. Remitter vs. Beneficiary). |
| **Skew & Resilience** | Hot merchants -> **Sharded Staging Credit Ledger + 2s Sweeper**; Slow banks -> **Per-Bank Bulkheads, Adaptive Circuit Breakers & Live Bank Health Broadcast**. |
