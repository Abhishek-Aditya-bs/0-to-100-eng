[← Reading Docs Index](README.md) · Masterclass 05 · Late-2026 Edition

# Security Engineering Masterclass: Cryptography, Identity, AppSec & Cloud Defense

> **Staff-level security is a routing problem, not a CVE list.** Map any system from asset → trust boundary → class-killing control across applied AEAD/PKI/NIST PQC, OAuth 2.1/OIDC/Passkeys, ReBAC/SPIFFE Zero-Trust, OWASP Top 10:2025, SLSA 1.1/Sigstore supply chains, Cloud IAM, Spring Security, and incident response.

*(Linux boot, capabilities, `seccomp`, Landlock, and SEV-SNP/TDX live in [OS Fundamentals Ch 16–17](../os-fundamentals/05-isolation-time-and-tracing/16-boot-ipc-and-linux-security-primitives.md); Kubernetes RBAC & runtime security live in [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md).)*

## Table of Contents

- [Module 1: Threat Modeling, Applied Cryptography, PKI & KMS](#module-1-threat-modeling-applied-cryptography-pki-kms)
- [Module 2: Identity, AuthN, OAuth 2.1 / OIDC, JWTs & Sessions](#module-2-identity-authn-oauth-21-oidc-jwts-sessions)
- [Module 3: Authorization Architecture & Zero-Trust Workload Identity](#module-3-authorization-architecture-zero-trust-workload-identity)
- [Module 4: Application, Browser, JVM & API Security (OWASP Top 10:2025)](#module-4-application-browser-jvm-api-security-owasp-top-102025)
- [Module 5: Supply Chain, Secrets, Cloud IAM & Infrastructure Defense](#module-5-supply-chain-secrets-cloud-iam-infrastructure-defense)
- [Module 6: Secure SDLC, Spring Security, Detection, IR & Compliance](#module-6-secure-sdlc-spring-security-detection-ir-compliance)

---

# Module 1: Threat Modeling, Applied Cryptography, PKI & KMS

Security engineering fails when teams treat controls as a checklist instead of routing them to real trust boundaries. A scanner finds known Common Vulnerabilities and Exposures (CVEs); only a threat model catches the design flaw where `GET /v1/exports/1048576` returns another tenant's PDF with a valid Java Web Token (JWT) and a clean Web Application Firewall (WAF).

## 1.1 Threat Modeling as Routing: Assets, Boundaries & Fail-Closed Design

Treat threat modeling as a 60-minute, four-question routing loop: **Asset → Trust Boundary → Control → Automated Test**. A trust boundary is any line across which you stop enforcing assumptions and must re-verify (machine, process, network segment, principal, or tenant).

The most commonly breached boundary has no firewall: **tenant A vs tenant B inside one JVM and one HikariCP database pool**. Enforcing isolation only via `WHERE tenant_id = ?` in 200 repositories breaks the moment one endpoint, Kafka consumer, `@Scheduled` job, or analytics replica forgets it.

```text
  Tenant A req             Tenant B req
       │                        │
  ┌────▼────┐              ┌────▼────┐
  │Thread-17│              │Thread-42│
  └────┬────┘              └────┬────┘
  ═════╪════════════════════════╪═════  TB: Tenant Bound
       └───────────┬────────────┘       (code + DB RLS)
            ┌──────▼──────┐
            │ HikariCP    │  SET LOCAL app.tenant_id = ?
            │ shared pool │  (SET without LOCAL leaks!)
            └──────┬──────┘
            ┌──────▼──────┐
            │ PostgreSQL  │  ENABLE + FORCE ROW LEVEL SEC
            └─────────────┘  (app role MUST NOT own table)
```

- **Complete Mediation:** Put mediation at the narrowest waist all paths share (PostgreSQL `ENABLE` + `FORCE ROW LEVEL SECURITY` with `SET LOCAL` per transaction; non-owner app role). Return `404`, never `403`, on unauthorized object IDs to prevent enumeration oracles.
- **STRIDE-per-Element** prompts systematic discovery on a Data Flow Diagram (DFD); **Attack Trees** model multi-step chains (`OR` vs `AND` nodes) and prune "movie threats" (e.g., TEMPEST) to focus engineering time; **Abuse Cases** catch business-logic flaws (e.g., refund > payment) invisible to STRIDE.

| Letter | Threat | Violated Property | Primary Control |
|---|---|---|---|
| **S** | Spoofing | Authenticity | AuthN, mTLS, `aud` check |
| **T** | Tampering | Integrity | AEAD, HMAC, strict DTOs |
| **R** | Repudiation | Non-repudiability | Append-only hash-chained log |
| **I** | Info Disclosure | Confidentiality | RLS, encryption, tenant keys |
| **D** | Denial of Service | Availability | Bounded pages/queues, caps |
| **E** | Elevation of Priv | Authorization | Least privilege, separation |

- **Ranking & Risk Math:** Abandon DREAD (sums non-commensurable ordinals without anchors). Use anchored `Risk = Likelihood (1–5) × Impact (1–5)` plus attacker entry rung (`C0` internet scanner → `C7` signing-key compromise). Reserve CVSS/EPSS/CISA KEV strictly for third-party CVEs.
- **Defense-in-Depth & Fail-Closed:** Layered controls reduce risk multiplicatively (`R_res = R × (1 - e1) × (1 - e2)`) **only if they fail independently** (app check + DB RLS ≠ two app checks reading the same `ThreadLocal`). Default to deny (`anyRequest().authenticated()`). Fail **closed** on AuthN/AuthZ outages; degrade (fail open or local fallback) on non-security enrichment or rate-limit caches to avoid self-inflicted DoS.

## 1.2 Symmetric & Hash Primitives: Compose, Never Invent

Almost zero production incidents break AES itself; nearly all break **composition**: wrong mode, reused nonce, unauthenticated ciphertext, or timing-leaky comparison.

- **Why ECB & Unauthenticated CBC Fail:** Electronic Codebook (ECB) encrypts equal 16-byte blocks to identical ciphertext (leaking data patterns — Adobe 2013; Java's bare `Cipher.getInstance("AES")` silently defaults to `AES/ECB/PKCS5Padding`!). Unauthenticated Cipher Block Chaining (CBC) is malleable and leaks plaintext byte-by-byte via **padding oracles** (~2,048 requests per 16-byte block; POODLE, Lucky 13). Never decrypt unauthenticated ciphertext (always **Encrypt-then-MAC** or native AEAD).
- **Authenticated Encryption with Associated Data (AEAD):** The only acceptable default. `seal(k, nonce, plaintext, aad) → ct ‖ tag` guarantees confidentiality and integrity in one call. Always bind record context in `aad` (e.g., `tenant=acme;table=ssn;kv=3`) so an attacker cannot swap encrypted rows across tenants.
  - **AES-256-GCM:** Default on x86/ARM servers with hardware AES-NI (~2.6–2.8 GB/s per core).
  - **ChaCha20-Poly1305:** Default on CPUs lacking AES hardware (constant-time in software, 1.5–4× faster than software AES).
- **Catastrophic GCM Nonce Reuse:** GCM uses Counter (CTR) mode plus a polynomial hash (GHASH). Reusing `(key, nonce)` cancels the keystream (`C1 ⊕ C2 = P1 ⊕ P2`, enabling crib-dragging) **and** exposes a polynomial equation in the GHASH authentication key `H` (Joux's forbidden attack), permanently forging arbitrary tags.
  - With random 96-bit nonces, birthday collision probability is `P ≈ q² / 2^97`. NIST SP 800-38D caps random-IV GCM at **2^32 messages (~4.3B) per key** and **64 GiB per message**.
  - **Safe patterns:** Deterministic `write_iv ⊕ seq` (TLS 1.3 / Kafka offsets), rekey via HKDF, or misuse-resistant **AES-GCM-SIV** (RFC 8452, leaks only equality on reuse) and **XChaCha20-Poly1305** (192-bit random nonces, safe indefinitely).
  - **Key Commitment:** Raw AES-GCM/ChaCha20-Poly1305 are *not* key-committing (one crafted ciphertext can validly decrypt under two keys — partitioning oracles). Store key ID in AAD/header; never trial-decrypt across a loop of keys.

```text
  GCM Nonce Reuse Catastrophe (same key k, same nonce N)
  ──────────────────────────────────────────────────────
  Msg 1: C1 = P1 ⊕ S,   T1 = GHASH_H(C1) ⊕ AES_k(J0)
  Msg 2: C2 = P2 ⊕ S,   T2 = GHASH_H(C2) ⊕ AES_k(J0)
  ──────────────────────────────────────────────────────
  C1 ⊕ C2 = P1 ⊕ P2       ──► Confidentiality LOST
  T1 ⊕ T2 = poly(H) = 0   ──► Solve for H: Forgery OPEN
```

- **Hashing & MACs:** Use **SHA-256** (or SHA-3/BLAKE3); MD5 and SHA-1 collisions cost seconds to <$10k on GPUs. Plain Merkle–Damgård hashes (`SHA-256(secret ‖ msg)`) suffer **length-extension attacks** — always use **HMAC-SHA256** (`H((k'⊕opad) ‖ H((k'⊕ipad) ‖ m))`) and verify tags in constant time (`MessageDigest.isEqual`, never `Arrays.equals` or `String.equals`, which leak matching prefix bytes via timing).
- **KDFs — High Entropy vs Passwords:** Never conflate them.
  - **HKDF (RFC 5869, JDK 25 `KDF`):** Extract uniform key from high-entropy input (e.g., ECDH secret), then Expand distinct subkeys bound by domain-separating `info` labels (`"svc:v3:enc"`, `"svc:v3:mac"`).
  - **Argon2id (RFC 9106):** Memory-hard password hashing. At OWASP baseline (`m=19 MiB, t=2, p=1`), memory bandwidth on an RTX 5090 (1.79 TB/s ÷ 76 MiB traffic/guess) caps guessing at **≤ 23.5 kH/s** (vs 240 GH/s for MD5 and 27.7 GH/s for SHA-256). bcrypt (4 KiB state, 72-byte silent truncation) is weaker against ASICs. Bound concurrent Argon2id calls with a `Semaphore` so login bursts cannot trigger OOM (200 concurrent × 19 MiB = 3.8 GiB).

| Primitive | Input Type | Standard Choice | Critical Rule |
|---|---|---|---|
| AEAD | Bulk data + AAD | AES-256-GCM / XChaCha20 | Never reuse `(key, nonce)` |
| MAC | Auth integrity | HMAC-SHA256 | Constant-time verify only |
| Fast KDF | High-entropy key | HKDF-SHA256 | Distinct `info` per key |
| Password KDF | User password | Argon2id (19 MiB, t=2) | Pepper *after* slow hash |

## 1.3 Public-Key Cryptography, PKI & Post-Quantum Standards

Asymmetric crypto solves symmetric's `n(n-1)/2` key-distribution explosion, but encryption without authentication still fails against an active Man-in-the-Middle (MITM). Public Key Infrastructure (PKI) binds names to public keys.

- **RSA vs ECC vs Ed25519:** Never use raw RSA (deterministic, homomorphically malleable `E(2)·E(3)=E(6)`) or PKCS#1 v1.5 encryption (Bleichenbacher/ROBOT/Marvin padding oracles; Java's bare `Cipher.getInstance("RSA")` defaults to v1.5!). Use **RSA-OAEP** (encryption) and **RSA-PSS** (signatures), or prefer Elliptic Curve Cryptography (ECC).
  - **ECDSA P-256** signs **63× faster** than RSA-2048 with ~10× smaller private keys (121 B vs 1,192 B), and RSA-2048 only yields 112-bit security (deprecated by NIST after 2030). However, reusing an ECDSA signing nonce `k` leaks the private key via two linear equations (PS3, Android wallets).
  - **Ed25519 (RFC 8032):** Deterministic nonce `H(prefix ‖ m)`, constant-time, 32 B keys, 64 B sigs, immune to ASN.1 DER parser bugs (e.g., Java CVE-2022-21449). Public WebPKI CAs still restrict TLS server certs to P-256/P-384/RSA; use Ed25519 for SSH, JWTs, Sigstore, and internal PKI.
- **X.509 Chains & Path Validation:** Offline Root CA (HSM, 10–25 yr) signs Online Intermediate CA (3–8 yr) signs Leaf cert (Domain Validation (DV) proves DNS control only). Clients validate `subjectAltName` (SAN — CN is ignored), `basicConstraints` (`CA:TRUE`), `keyUsage`/`extendedKeyUsage` (`serverAuth` vs `clientAuth`), and `nameConstraints` (restricting CA namespace), then perform **hostname matching separately** (in Netty/Java, set `EndpointIdentificationAlgorithm("HTTPS")`).
- **CT, ACME & Short-Lived Certs:** Any of ~150 browser-trusted roots can misissue for your domain. **Certificate Transparency (CT)** requires every public cert to carry ≥ 2 Signed Certificate Timestamps (SCTs) from distinct append-only Merkle-tree log operators (now migrating to CDN-backed `static-ct-api` tiles); pair with DNS `CAA` records and CT monitors. Automate via **ACME** (`http-01`, `tls-alpn-01`, or `dns-01` for wildcards/internal) + **ACME Renewal Information (ARI, RFC 9773)** as CA/B Forum Ballot SC-081v3 shrinks max cert lifetimes: **200d (2026) → 100d (2027) → 47d (2029)**, with Let's Encrypt offering 6-day short-lived certs.
- **Revocation Reality:** Live Online Certificate Status Protocol (OCSP) fails open (blocking it defeats it) and leaks browsing privacy — Let's Encrypt shut down OCSP entirely. OCSP stapling fixes latency/privacy but attackers simply omit the staple (Must-Staple causes hard outages). Modern browsers rely on short lifetimes plus **CRLite** (Firefox's few-MB Bloom-filter cascade over the entire CT universe, exact and offline) or curated CRLSets.
- **NIST Post-Quantum Cryptography (PQC):** Shor's algorithm breaks RSA/ECC/DH. Key exchange is urgent *now* ("harvest now, decrypt later"); signatures can follow later.
  - **FIPS 203 (`ML-KEM` / Kyber):** Lattice key encapsulation. Hybrid TLS deploys **`X25519MLKEM768`** (see [Networking Masterclass](04-networking-engineering-masterclass.md) for TLS 1.3 handshake wire details).
  - **FIPS 204 (`ML-DSA` / Dilithium):** Lattice signatures (1,312 B pubkey, 2,420 B sig — driving Merkle Tree Certificates to prevent 10 KB TLS handshakes).
  - **FIPS 205 (`SLH-DSA` / SPHINCS+):** Stateless hash-based backup signatures (32 B pubkey, 7,856 B sig).

## 1.4 Key Management, Envelope Encryption & HSMs

Encryption trades "protect 40 TB" for "protect 32 bytes." Keys are small, silently copyable, and catastrophic if lost. Never store root keys in env vars (leaks via `/proc/<pid>/environ`, child processes, heap dumps, Actuator `/env`, CI logs) — env vars hold *pointers* (`KMS_KEY_ARN`), while workload identity exchanges short-lived tokens for KMS sessions.

```text
  WRITE PATH (Envelope Encryption)
  ┌────────┐ 1. GenerateDataKey(KEK, aad=tenant:acme)
  │  App   ├───────────────────────────────────►┌─────┐
  │ (heap) │◄───────────────────────────────────┤ KMS │
  │        │ 2. { plain DEK(32B), wrapped DEK } │(HSM)│
  └───┬────┘                                    └─────┘
      │ 3. ct‖tag = AES-256-GCM(DEK, data, aad=acme)
      │ 4. zeroise plaintext DEK in memory
      ▼
  ┌───────────────────────────────────────────────────┐
  │ Store: [hdr][wrapped DEK ~200B][12B IV][ct][tag]  │
  └───────────────────────────────────────────────────┘
```

- **Envelope Math & DEK Granularity:** One in-region KMS call takes ~5–20 ms — the same wall-clock time as locally encrypting 10–40 MB with AES-NI. At 1B records/mo, 1 KMS call/record costs **$3,000/mo** + 230 GB overhead; amortizing 1 DEK per 1,000 records (or S3 Bucket Keys) drops cost 1,000× to **$3/mo**. Cache DEKs with strict bounds (`age`, `messages ≤ 10k`, `bytes`) and include the **full `EncryptionContext`** in the cache key.
- **Rotation Without Re-Encrypting Petabytes:** Separating KEK from DEK turns a data-sized problem into a key-sized one. For a 12 TB table with 420k DEKs (1 per 10k rows):
  - **Type 1 (KMS auto-rotation):** Rotates KEK material behind same ID; old material kept for reads (bounds cryptoperiod, zero IO, does not remediate a leaked DEK).
  - **Type 2 (KEK swap / rewrap):** Unwrap + rewrap 420k DEKs = 840k KMS calls = **$2.52 in ~84s**; 12 TB data untouched.
  - **Type 3 (Full DEK re-encrypt):** Required if a DEK leaked = **4.2 hours & ~40 TB write IO** (use resumable keyset-paged batch jobs; disable old key, wait, *then* schedule destroy).
- **Crypto-Shredding Trap:** Per-tenant keys derived via `HKDF(master, tenant_id)` give isolation but are **undeletable** because anyone with the master can recompute them. GDPR erasure requires **stored random per-tenant branch keys** (wrapped by KMS) — and still requires accounting for key-store backups, plaintext caches, and search/analytics indexes.
- **HSMs & Cloud KMS Limits:** Hardware Security Modules (**HSMs**) enforce non-extractability (`CKA_SENSITIVE=TRUE`, `CKA_EXTRACTABLE=FALSE`) inside tamper-responsive **FIPS 140-3 Level 3** hardware (zeroises keys on intrusion). Cloud KMS *is* a multi-tenant FIPS 140-3 L3 HSM fleet ($1/key/mo vs ~$2,200/mo for dedicated HA CloudHSM/Managed HSM). Watch KMS operational guardrails:
  - Separate key-admin (`PutKeyPolicy`, `ScheduleKeyDeletion` + MFA) from key-use (`Decrypt` conditioned on `kms:EncryptionContext`).
  - **Quotas shape architecture:** AWS KMS gives ~100k symmetric ops/s, only **1,000 asymmetric ops/s** (never sign per-request JWTs directly in KMS!), and **1,800 ops/s** on External Key Stores (XKS). Bring Your Own Key (BYOK) proves *provenance* + instant kill switch, not custody; XKS gives custody at the cost of coupling storage uptime to your HSM (`99.999% × 99.9% ≈ 43 min/mo` outage).

```bash
# Audit cert chain, SAN, expiry & key match
openssl s_client -connect api.example.com:443 -showcerts
openssl x509 -in cert.pem -noout -dates \
  -ext subjectAltName
# Verify PKCS#12 uses PBES2 + >=600k iterations (not 10k)
openssl pkcs12 -info -in svc.p12 -nokeys -passin file:pw
```

---

# Module 2: Identity, AuthN, OAuth 2.1 / OIDC, JWTs & Sessions

Authentication converts an unverifiable HTTP claim into a bounded-confidence belief, then mints a bearer credential that inherits that belief for hours. Your account's security is always the **minimum** over every path that mints a session — including password reset and the IT help desk.

## 2.1 Authentication, Password Hardening & FIDO2 Passkeys

- **Modern Password Policy (NIST SP 800-63B-4):** Require **≥ 15 characters** for single-factor passwords (≥ 8 if MFA-protected), allow ≥ 64 chars + spaces + NFC-normalized Unicode, and **ban** composition rules (produce predictable `Password1!`), forced 90-day rotation (produces `Winter2026!`), and security questions.
  - Replace complexity rules with a breach blocklist: query **Have I Been Pwned** via its k-anonymity range API (send only the first 5 hex chars of `SHA-1(pw)` → receive ~800 suffixes locally; fail open on timeout or use a local Bloom filter).
  - **Storage & Migration:** Store `HMAC(K_pepper, Argon2id(salt, pw))` (pepper *after* the slow hash so you can rotate `K_pepper` offline without plaintext passwords). Migrate legacy hashes lazily on login (`DelegatingPasswordEncoder` + `UserDetailsPasswordService`); never wrap bare `bcrypt(md5(pw))` (vulnerable to **password shucking** from leaked MD5 corpora).
  - **Enumeration Defense:** On unknown usernames, hash a precomputed `DUMMY_HASH` with identical Argon2id parameters to eliminate the ~95 ms timing oracle.
- **Why TOTP, SMS & Push Fall to Phishing:** Time-based One-Time Passwords (TOTP, RFC 6238 — encrypt seeds in DB, consume counter `T > last_T`, drift ±1), SMS (NIST "restricted" authenticator; vulnerable to SIM swap & SS7), and push prompts (MFA bombing → mitigate with **number matching**) all share a fatal flaw: **Adversary-in-the-Middle (AiTM)** reverse proxies (Evilginx, Tycoon2FA) sit between user and real site, relay the password + OTP in real time, and steal the resulting session cookie.
- **FIDO2 / WebAuthn Passkeys (Phishing-Resistant by Math):** Asymmetric challenge-response where the **browser** writes the true URL-bar `origin` into `clientDataJSON` and the authenticator hashes `rpId` into `authenticatorData`. No shared secret exists on the server, and an AiTM proxy on `acme.evil.com` produces a signature for the wrong origin that the real server cryptographically rejects without user vigilance.

```text
  Browser (acme.com)          RP Server      Authenticator
    │ 1. POST /login/opts         │                │
    ├────────────────────────────►│ 32B challenge  │
    │◄────────────────────────────┤ (in session)   │
    │ 2. credentials.get()        │                │
    ├─────────────────────────────┼───────────────►│
    │  origin=https://acme.com    │ UV (biometric) │
    │◄────────────────────────────┼─sign(authData‖ │
    │ 3. POST /login/finish       │  SHA256(cli))  │
    ├────────────────────────────►│                │
    │  Verify challenge, origin,  │                │
    │  rpIdHash, UP/UV flags, sig │                │
```

- **Server Verification Checklist:** Verify (1) single-use server-stored `challenge`, (2) exact `origin` allowlist, (3) `type == "webauthn.get"`, (4) `rpIdHash == SHA-256(rpId)`, (5) `UP` bit and `UV` bit (if requested), (6) signature over `authData ‖ SHA-256(clientDataJSON)`, (7) credential belongs to the target user. **Synced passkeys** (`BE=1, BS=1` in iCloud/Google/1Password) satisfy **AAL2**; **device-bound hardware keys** (YubiKey/TPM, `BE=0`) satisfy **AAL3**.
- **Stuffing, Spray & Recovery Defense:** Per-account lockout alone is a remote DoS and misses slow password sprays (0.12 req/s) and residential-proxy credential stuffing. Layer Redis counters *before* Argon2id: `account` (backoff, hard cap 100 attempts), `ip`, `/24` ASN, **`distinct_accounts:ip`** (>5/hr is the strongest stuffing signal), and `global_failure_ratio`. Harden account recovery with hashed 256-bit single-use tokens (≤ 1h TTL), **24–72h cooling-off delays** with cancel-link notifications to all channels, and mandatory session revocation on reset.

## 2.2 OAuth 2.1 & OpenID Connect (OIDC)

OAuth is a **delegation** protocol producing a capability (Access Token); OpenID Connect (OIDC) is a thin **authentication** layer on top producing a login receipt (ID Token).

- **OAuth 2.1 Baseline (`draft-ietf-oauth-v2-1-18`):** Consolidates RFCs 6749/6750/7636/8252/9700 into the enforced baseline across modern Identity Providers (IdPs):
  1. **Proof Key for Code Exchange (PKCE, `S256`)** is **mandatory for ALL clients** (public *and* confidential — defeats code interception and code injection).
  2. **Implicit** (`response_type=token` — leaks tokens to JS/history) and **Resource Owner Password Credentials (ROPC)** (`grant_type=password` — breaks MFA/passkeys) are **deleted**.
  3. **Exact byte-for-byte `redirect_uri` matching** (kills open-redirect chains; ephemeral port exception only for native loopback `127.0.0.1`).
  4. **No bearer tokens in query strings** (`Authorization: Bearer` header only); check `iss` in authz response (RFC 9207) to defeat multi-AS **mix-up attacks**; rotate or sender-constrain refresh tokens.

```text
  Browser           Client (BFF)         Authz Server (AS)
    │ 1. Login          │                       │
    ├──────────────────►│ gen verifier v (32B), │
    │                   │ chall = B64U(SHA256(v))
    │                   │ gen state, nonce      │
    │◄── 302 /authorize─┤ (+chall, state, nonce)│
    ├───────────────────┼──────────────────────►│
    │ 2. AuthN + consent (passkey / MFA)        │
    │◄── 302 /cb?code&state&iss ────────────────┤
    ├──────────────────►│ verify state & iss    │
    │                   │ 3. POST /token (back) │
    │                   │   code + v + clientAuth
    │                   ├──────────────────────►│
    │                   │  check SHA256(v)==chall
    │                   │◄── access, refresh, id│
    │◄─ Set-Cookie sid ─┤ (tokens stay on BFF!) │
```

- **Three Random Values, Three Jobs:** `code_verifier` (checked by AS → defeats code interception/injection), `state` (checked by client → defeats callback/login CSRF), `nonce` (echoed inside signed ID Token → defeats ID token replay). Single-use codes must **revoke already-issued tokens** if replayed.
- **M2M & Other Grants:** Use **Client Credentials** (`private_key_jwt` RFC 7523, mTLS, or SPIFFE workload identity — never long-lived shared secrets; no refresh tokens). Disable the **Device Authorization Grant (RFC 8628)** unless required — attackers abuse it in social-engineering phishing (Storm-2372).

| Property | ID Token (OIDC — AuthN) | Access Token (OAuth — AuthZ) |
|---|---|---|
| Answers | Who signed in, when, how | What bearer may call |
| Audience (`aud`) | The Client (`client_id`) | Resource Server (`resource`) |
| Validated by | Client (once at login) | API / RS (every request) |
| Sent to APIs? | **NEVER** | Yes (`Authorization` header) |

- **Identity & Audience Rules:** Key user tables on `(iss, sub)` — **never `email`** (mutable, enables account-linking takeover). Send RFC 8707 `resource` indicators so each API gets a dedicated `aud`-restricted token (also mandatory in Model Context Protocol (MCP) tool auth).
- **Defeating Stolen Bearer Tokens:** A bearer token is cash. **Demonstrating Proof-of-Possession (DPoP, RFC 9449)** binds access/refresh tokens to a client-held keypair via a per-request signed `DPoP` header matching the token's `cnf.jkt` thumbprint (required by FAPI 2.0); **mTLS (RFC 8705)** binds via client cert `x5t#S256` for service-to-service. For browser SPAs, use a **Backend-for-Frontend (BFF)** so tokens stay server-side and the browser holds only an `HttpOnly` session cookie (XSS can ride the session live, never exfiltrate reusable tokens).

## 2.3 JWT Internals, Revocation & Classic Attacks

A compact JSON Web Signature (JWS) is `base64url(header).base64url(payload).base64url(sig)` signed over the exact ASCII wire bytes of `header.payload`. **JWS is signed, NOT encrypted** — anyone can decode claims. Reach for 5-part JSON Web Encryption (JWE, sign-then-encrypt with `cty:"JWT"`) only when sensitive claims must traverse untrusted intermediaries; usually, omit PII or use opaque tokens.

- **Five Classic JWT Vulnerabilities:**

| Bug / Attack | Exploit Mechanics | Mandatory Fix |
|---|---|---|
| 1. `alg: none` | Header sets `"alg":"none"`, empty trailing sig | Pin allowlisted `alg`; reject `none` |
| 2. `RS256→HS256` | Sign HMAC using public RSA PEM as secret | Pin `alg` + typed `RSASSAVerifier` |
| 3. Missing claims | Omit `aud`/`iss`/`exp` check; ms vs sec `exp` | Exact `iss`, `aud` ∈ me, `exp`±60s |
| 4. `kid`/`jwk` inj | `kid: ../../dev/null` or SQLi; self-signed `jwk` | Opaque map lookup; ignore `jwk`/`jku` |
| 5. JWKS stalls/DoS | Bogus `kid` floods IdP or stale cache breaks rot | Refresh-ahead + rate-limited JWKS |

- **Watch Out:** Never call `decode()`/`getUnverifiedClaims()` before verifying the signature; never fall back to a token's embedded `jwk` header on unknown `kid` (CVE-2026-27962); for HS256, require ≥ 256-bit CSPRNG secrets (one RTX 5090 cracks 8-char alphanumeric HS256 secrets in ~5 min at 4.85 GH/s). Where you control both ends and want `alg`-confusion eliminated by design, **PASETO v4** nails algorithm to version (`v4.public` = Ed25519).
- **The Stateless Revocation Dilemma:** A stateless JWT cannot be retracted before `exp` (average exposure after revocation is `TTL / 2`). Solve it with layered patterns:
  1. **Short Access TTL (5–15 min) + Rotating Refresh Tokens with Reuse Detection:** Every refresh issues `RT_n+1` and retires `RT_n`. Presenting an already-rotated `RT` proves theft → **revoke the entire token family** and force re-auth. Use a single-flight lock (e.g., Redis `SETNX`) in clustered BFFs so concurrent tabs do not trigger false reuse revocations.
  2. **Global Logout Epoch / Redis Denylist:** Store a per-user `token_version` integer (bump on password reset / "sign out everywhere") or a Redis `jti` denylist sized by `revocations/day × TTL / 86400` (10k/day at 15 min TTL ≈ 104 entries ≈ 7 KB), with an explicit fail-open vs fail-closed policy.
  3. **Opaque-at-Edge + Gateway Introspection (RFC 7662)** minting short-lived internal JWTs, or compressed **OAuth Token Status Lists** (1 bit/token, ~tens of KB cached like JWKS).

## 2.4 Sessions, Cookies & CSRF

A cookie is **ambient authority**: the browser attaches it automatically based on destination host, never on which origin initiated the request.

- **Server-Side Sessions vs Stateless JWTs:** Sessions store `{uid, auth_time, amr, csrf, roles_epoch}` in Redis (~0.3 ms in-AZ, 400 MB for 1M sessions) keyed by `SHA-256(sid)` using a 128-bit CSPRNG ID, giving **instant `DEL` revocation**. Rotate the session ID on every privilege change (`changeSessionId()`, disable `;jsessionid=` URL tracking) to kill **session fixation**. Pair idle (15–30 min), absolute (4–8 h), and renewal timers. To defeat endpoint infostealers lifting live cookies, **Device Bound Session Credentials (DBSC)** binds short (~10 min) cookies to a non-exportable TPM key that refreshes them automatically.
- **Cookie Hardening:** Always ship:

```text
  Set-Cookie: __Host-sid=<128b-rand>; Path=/; Secure;
              HttpOnly; SameSite=Lax; Max-Age=28800
```

  - `HttpOnly` blocks JS exfiltration (`document.cookie`) — not XSS request riding.
  - `Secure` + HSTS (`includeSubDomains`) prevents plaintext transmission and HTTP shadow-cookie injection.
  - **`__Host-` prefix** enforces `Secure`, `Path=/`, and **no `Domain`**, defeating subdomain cookie tossing (remember: cookies are host-scoped, not origin-scoped, so `blog.example.com` is "same site" as `pay.example.com`).
  - **Explicit `SameSite=Lax` (or `Strict`):** Never rely on browser defaults — Chromium's absent-attribute default has a 2-minute `Lax+POST` hole, and Firefox/Safari still attach unattributed cookies on top-level cross-site POSTs. Even explicit `Lax` sends cookies on top-level cross-site `GET` navigations.

```text
  4-Layer CSRF Defense Stack (keep all four for cookies)
  ┌──────────────────────────────────────────────────────┐
  │ 4. Fetch Metadata: Sec-Fetch-Site ∈ {same-origin,    │
  │    same-site, none} (fallback: exact Origin list)    │
  ├──────────────────────────────────────────────────────┤
  │ 3. Explicit SameSite=Lax|Strict + __Host- prefix     │
  ├──────────────────────────────────────────────────────┤
  │ 2. Synchronizer Token (XOR-masked vs BREACH) or      │
  │    HMAC-signed Double-Submit bound to session ID     │
  ├──────────────────────────────────────────────────────┤
  │ 1. Zero state changes on GET / HEAD (ever!)          │
  └──────────────────────────────────────────────────────┘
```

- **Why Naive Double-Submit Fails:** Comparing an unsigned cookie to a form field breaks if any sibling subdomain tosses a known cookie (`Domain=example.com`); sign `HMAC(K, sid ‖ ":" ‖ ts)` so it binds to the victim's session. For JSON APIs, reject non-`application/json` `Content-Type` (blocks `<form enctype="text/plain">`). Disable CSRF *only* on strictly cookie-free bearer-token endpoints.
- **Clickjacking:** Send `Content-Security-Policy: frame-ancestors 'none'` + `X-Frame-Options: DENY`. Because **DoubleClickjacking** bypasses iframes via popups, gate destructive actions behind re-auth or typed confirmation.

```bash
# Live CSRF probe: cross-site POST w/ valid cookie -> 403!
curl -s -o /dev/null -w "%{http_code}\n" -X POST \
  -H "Origin: https://evil.example" \
  -H "Cookie: __Host-sid=<live-sid>" \
  -d "to=attacker&amount=1" https://app.example/transfer
# Inspect JWT payload offline (never trust unverified)
cut -d. -f2 <<<"$JWT" | tr '_-' '/+' | base64 -d 2>&-
```

---

# Module 3: Authorization Architecture & Zero-Trust Workload Identity

Authentication proves *who* is calling; authorization proves
whether that caller may perform *this action* on *this
specific object*. OAuth scopes (`invoices:read`) are coarse
API-surface filters minted before any object ID exists —
treating a scope as authorization is the root cause of most
data breaches.

## 3.1 Authorization Models & Role Explosion

Every authorization system splits into four architectural
roles: **Policy Administration Point (PAP)** authors rules,
**Policy Decision Point (PDP)** evaluates them, **Policy
Information Point (PIP)** supplies facts (DB, tuple store),
and **Policy Enforcement Point (PEP)** blocks denied calls.

```text
  Request ──► [ PEP: API / Service / DB RLS ]
                  │                  ▲
                  │ ask(sub,act,obj) │ PERMIT / DENY
                  ▼                  │
              [ PDP: Rego / Cedar / Zanzibar ]
                  ▲                  ▲
         publishes│                  │facts / tuples
            [ PAP: Git/CI ]    [ PIP: DB / Graph ]
```

**Why RBAC explodes (the product law):** Role-Based Access
Control (RBAC) maps `Users → Roles → Permissions`, but
permissions reference object *types*, not instances. If
decisions depend on `k` independent dimensions of size `d_i`,
required roles grow as the **product**: `|R| = Π d_i`.

- 6 job functions × 4 scopes × 3 envs × 2 data classes =
  `144` roles (manageable).
- Add an instance dimension (`editor-of-folder-9931`) across
  800 tenants × 90 folders = `72,000` folders → **10.4M**
  roles. Any role name containing an ID signals RBAC failure.

**Attribute-Based Access Control (ABAC)** computes
`f(subject, action, object, env)` dynamically, turning the
product into a sum (`Σ d_i`). It excels at contextual rules
("managed device during business hours"), but struggles with
attribute freshness and reverse listing ("which of 4M docs
may Alice see?").

**Policy-as-Code Engines:**
- **Open Policy Agent (OPA / Rego):** Datalog-inspired,
  untyped, universal across Kubernetes, Envoy, and apps.
  Always set `default allow := false` (undefined ≠ false)
  and collect `deny` sets for deny-overrides. OPA's **Compile
  API (partial evaluation)** marks `input.resource` unknown
  and emits residual SQL `WHERE` predicates — solving list
  filtering in one indexed DB query instead of N+1 checks.
- **AWS Cedar:** Schema-typed, non-Turing-complete, fixed
  deny-overrides (`forbid` always beats `permit`). Modeled
  in Lean and lowered to SMT formulas (`cedar-lean-cli`),
  proving policy equivalence ("did this refactor widen
  access?") mathematically rather than via spot tests.

**Relationship-Based Access Control (ReBAC) & Zanzibar:**
Google **Zanzibar** (and open implementations **SpiceDB**,
**OpenFGA**) stores authorization as a graph of tuples:
`object#relation@subject`, e.g. `(doc:42, viewer, user:alice)`
or userset edges `folder:eng#editor@group:eng#member`.
Namespace rewrites define recursive traversal via
`tuple_to_userset` (inheriting folder viewers to child docs).

```text
  Zanzibar Check & The "New-Enemy" Bug (Solved by Zookies)
  ────────────────────────────────────────────────────────
  t0: Anne removes Bob from folder:secret
  t1: Anne writes sensitive content to doc:42 in folder
  BUG: Read serves t1 content, PDP uses cached t0-ε ACL
       → Bob reads content written AFTER his removal!

  FIX (Zookie / ZedToken):
  1. Write tuple/content → PDP returns opaque timestamp Z
  2. Store Z on the content row in Postgres
  3. Read loads doc + Z → Check(..., at_least_as_fresh: Z)
  4. PDP evaluates at quantized snapshot ≥ Z (cacheable!)
```

- **Operational traps:** Permits short-circuit union branches
  in ~3–11 ms, whereas **denials exhaust every branch** (your
  p99 attack surface). Never default to `fully_consistent`
  (bypasses cache); use `at_least_as_fresh`. Keep Postgres
  and the tuple store consistent via a **transactional
  outbox** (`TOUCH` writes are idempotent).

| Model | Stored Facts | Best For | Failure Mode |
|---|---|---|---|
| **RBAC** | `O(U·R + R·P)` | Coarse org roles | Role explosion / no IDs |
| **ABAC** | `O(rules)` | Context (time, IP) | Listing & stale attrs |
| **Policy** | Rego / Cedar | Cross-stack rules | Untyped drift (Rego) |
| **ReBAC** | `O(E)` tuples | SaaS doc/org trees | Context & dual-write |

Production SaaS stacks compose all three: **RBAC** for coarse
capabilities, **ReBAC** for object graphs, and **ABAC**
caveats/conditions on top.

## 3.2 Multi-Tenant Isolation

Silo (DB per tenant) and bridge (schema per tenant) isolate
strongly but rarely scale past thousands of tenants. Pooled
tables (`tenant_id` column) require **fail-closed data-layer
enforcement** so a forgotten `WHERE` clause cannot leak data:

1. **Tenant comes ONLY from the verified token** — never from
   `/tenants/{id}`, `X-Tenant-Id`, or JSON bodies (if present
   in a URL for routing, assert equality or return `404`).
2. **Ban unscoped repo calls** (`findById`) on tenant-owned
   entities via ArchUnit; require `findByIdAndTenantId`.
3. **PostgreSQL Row-Level Security (RLS)** enforces isolation
   even on native queries, reporting jobs, and migrations:

```sql
ALTER TABLE invoices ENABLE ROW LEVEL SECURITY;
ALTER TABLE invoices FORCE ROW LEVEL SECURITY; -- owner!

CREATE POLICY tenant_iso ON invoices
  USING (tenant_id = current_setting('app.t', true)::uuid)
  WITH CHECK (
    tenant_id = current_setting('app.t', true)::uuid);
```

- Always set the tenant inside a transaction using
  `SELECT set_config('app.t', ?, true)` (`true` = `SET LOCAL`).
  Plain `SET` is session-scoped and **leaks Tenant A into
  Tenant B** on the next HikariCP pooled connection reuse.
- Mirror tenant scoping across **Redis keys**
  (`invoice:<tenant>:<id>`), search filters, and async
  workers (which otherwise run with no RLS context).

## 3.3 Zero-Trust & SPIFFE / SPIRE Workload Identity

Perimeter Virtual Private Networks (VPNs) are a "castle-and-
moat" rule: `if source_ip ∈ 10.0.0.0/8 then trust`. That is
an infinite-TTL, CIDR-granular authorization grant. Edge VPN
concentrators are high-value RCE targets, and once inside a
flat VPC of `N` services, attackers traverse `N(N-1)` edges
and reach hubs (auth, config, DB proxies) with huge
transitive closure.

**Zero-Trust Decision Function:** Every request verifies
identity, posture, freshness (`age ≤ τ`), and policy — never
network location. Shrinking credential lifetime `T` cuts
expected stolen-key utility to `T / 2`: replacing a static
CI key (mean detection `D ≈ 30 days`) with an hourly
credential (`T/2 = 30 min`) shrinks exposure by **1,440×**.
Renew at `f = 0.5` with `I = 5 s` retry for
`((1 - f)·T) / I = 360` attempts before expiry.

**Solving Secret Zero via Attestation:** To avoid infinite
bootstrap loops ("need a secret to call Vault"), an outside
observer vouches for the workload: Hardware (TPM / AWS Nitro)
> Platform (Kubernetes projected ServiceAccount token, cloud
IMDS) > Process (kernel PID/cgroup).

**SPIFFE** (Secure Production Identity Framework For
Everyone) standardizes workload names
(`spiffe://prod.acme.io/ns/pay/sa/orders`) and **SPIFFE
Verifiable Identity Documents (SVIDs)** — short-lived X.509
certs (dual `serverAuth`+`clientAuth` EKU, exactly one URI
SAN) for mutual TLS (mTLS), or audience-bound JWT-SVIDs.
**SPIRE** issues them in two attestation phases:

```text
  [ SPIRE Server (CA + Registry) ]
        ▲  1. Node Attestation (TPM / AWS IID / k8s PSAT)
        │  2. Agent SVID + registration entries
        ▼
  [ SPIRE Agent (DaemonSet, AF_UNIX socket) ]
        ▲  3. Workload connects (NO client secret sent)
        │  4. Out-of-band Workload Attestation:
        │     SO_PEERCRED→PID → /proc/cgroup → kubelet
        │  5. Stream rotating X509-SVID + Trust Bundle
        ▼
  [ Workload JVM / Envoy Sidecar / Ambient ztunnel ]
```

- **Socket is the credential:** Never mount the SPIRE agent
  socket into untrusted pods.
- **mTLS ≠ Authorization:** A valid SVID proves only that
  the peer belongs to your trust domain. Always enforce peer
  SPIFFE ID allowlists (in `SpiffeTrustManager` or mesh
  `AuthorizationPolicy`). Because mTLS is hop-by-hop, pass
  end-user delegation via **RFC 8693 Token Exchange** (not
  raw token forwarding), and **strip/overwrite**
  `x-forwarded-client-cert` (`Client-Cert`, RFC 9440) at the
  ingress PEP. (For mesh dataplane trade-offs, see
  [02-kubernetes-zero-to-production-masterclass.md](02-kubernetes-zero-to-production-masterclass.md).)

## 3.4 Cloud OIDC Workload Identity Federation

Eliminate static cloud API keys (`AWS_ACCESS_KEY_ID`, JSON
service account keys) completely by exchanging short-lived
platform OpenID Connect (OIDC) assertions at the cloud
Security Token Service (STS):

```text
  1. Platform signs short-lived OIDC JWT (aud, iss, sub)
  2. Cloud IAM trusts OIDC issuer URL + JWKS (one-time)
  3. Workload calls STS AssumeRoleWithWebIdentity(JWT)
  4. Cloud verifies iss/aud/sub → mints 15m–1h temp creds
```

| Platform | Mechanism | Subject / Trust Pinning |
|---|---|---|
| **AWS EKS** | IRSA or EKS Pod Identity | `system:serviceaccount:ns:sa` |
| **GCP GKE** | Workload Identity Fed. | `principal://.../ns/NS/sa/KSA` |
| **GitHub CI** | `id-token: write` OIDC | Exact `repo:org/r:ref:main` |
| **On-Prem** | AWS IAM Roles Anywhere | X509-SVID → `CreateSession` |

- **CI trust-policy traps:** Always pin `aud` and exact branch
  or environment — `StringLike: repo:org/*` lets any hacked
  docs repo deploy to production. Watch immutable GitHub OIDC
  `sub` IDs (`repo:org@123/repo@456:...`) that prevent
  org/repo name-reuse hijacking.

# Module 4: Application, Browser, JVM & API Security (OWASP Top 10:2025)

## 4.1 OWASP Top 10:2025 Shift & The Class-Kill Ladder

The active **OWASP Top 10:2025** standard reflects where
modern breaches actually land — silent authorization gaps,
config drift, poisoned build pipelines, and fail-open logic:

- **A01 Broken Access Control (#1):** Now **absorbs SSRF**,
  correctly framing Server-Side Request Forgery as a confused
  deputy abusing server network privileges.
- **A02 Security Misconfiguration (jumped to #2):** Default
  Actuator exposure, wildcard CORS, unsafe XML parsers, and
  cloud bucket drift now rival code bugs in breach impact.
- **A03 Software Supply Chain Failures (new):** Replaces
  "Vulnerable Components" to cover CI pipelines, unpinned
  plugins, dependency confusion (lock Maven via
  `<mirrorOf>*</mirrorOf>` + `maven-enforcer-plugin`), and
  self-propagating package worms stealing publish tokens.
- **A10 Mishandling of Exceptional Conditions (new):**
  Targets **fail-open** behavior (CWE-636) and verbose errors
  (CWE-209). Attackers intentionally trigger timeouts or pool
  exhaustion to force `catch (Exception e) { return true; }`.

```java
// Spring: @Transactional COMMITS on checked exceptions!
@Transactional(rollbackFor = Exception.class)
public void transfer(...) { /* atomic debit + credit */ }
```

Use sealed `Decision` types (`Allow | Deny | Unavailable`),
a single `@RestControllerAdvice` returning opaque correlation
IDs (never stack traces), and CI fault-injection tests that
stop the PDP container and assert `403`. Always fix at the
**Class-Kill Ladder** peak: *Type system / Runtime (RLS,
`serialFilter`) > Build gate (ArchUnit, `forbidden-apis`) >
Test > Code review*, verified against **OWASP ASVS 5.0**.

## 4.2 Injection Family: Data vs Code Control Plane

Every injection (SQL, NoSQL, OS command, template, SpEL) is
the same defect: untrusted bytes cross from the **data plane**
into an interpreter's **control plane**.

```text
  UNSAFE (String Concat — single mixed stream):
    "SELECT * FROM u WHERE name='" + x + "'"
    x = "' OR '1'='1" → lexer parses OR as SQL operator!

  SAFE (PreparedStatement — protocol separation):
    1. Parse('P'): "SELECT * FROM u WHERE name=$1" (AST)
    2. Bind ('B'): $1 = "' OR '1'='1" (opaque bytes)
    3. Exec ('E'): runs frozen plan; quotes are just data
```

**SQL & NoSQL Injection:**
- Always bind parameters (PostgreSQL extended protocol
  separates `Parse`/`Bind`; on MySQL set
  `useServerPrepStmts=true`). Re-parameterize **second-order
  SQLi** (data read back from your own DB is still untrusted).
- **What parameters CANNOT bind:** Table/column identifiers,
  `ORDER BY` columns, `ASC|DESC`, Spring Data `Sort.by(str)`,
  and MyBatis `${col}` (unlike safe `#{val}`). Never escape
  identifiers; map user strings through a **constant
  allowlist** (`Map<String, String>` or enum) and reject misses.
- **NoSQL operator injection:** JSON `{"pass": {"$ne": null}}`
  turns a string value into a MongoDB control operator. Disable
  server-side JS (`javascriptEnabled: false`) and deserialize
  into typed DTOs (`record LoginReq(String u, String p)`).

**OS Command Injection:** Never concatenate strings into
`sh -c` or `Runtime.exec(String)`. Pass an explicit argument
vector so `execve` invokes the binary with **no shell parser**:

```java
// SAFE on Unix: host="8.8.8.8; rm -rf /" is 1 literal arg
new ProcessBuilder("ping", "-c1", host).start();
```

On Windows, avoid launching `.bat`/`.cmd` wrappers with user
input (implicit `cmd.exe` re-parsing, CVE-2024-24576).

**Server-Side Template Injection (SSTI) & SpEL:**
- Returning a user-controlled Spring view name
  (`return "pages/" + name`) lets Thymeleaf preprocess
  `__${T(Runtime).getRuntime().exec("id")}__::x`. Keep view
  names constant (or allowlisted) and pass user data solely
  in the template model.
- In FreeMarker, set `ALLOWS_NOTHING_RESOLVER` to block
  `?new` class instantiation. In Jinja2, never build template
  strings from user input.
- Never pass user strings into `SpelExpressionParser`. Keep
  expressions constant, bind inputs via `ctx.setVariable`,
  and use `SimpleEvaluationContext` (blocks `T(...)` type
  access and constructors).

## 4.3 Browser Security: XSS, CSP, CORS & Clickjacking

Cross-Site Scripting (**XSS**) is remote code execution inside
the victim's browser **origin** `(scheme, host, port)`. An
`HttpOnly` cookie only blocks `document.cookie` reads — XSS
still calls authenticated APIs with ambient cookies and reads
CSRF tokens from the DOM.

- **Three XSS vectors:** *Reflected* (URL param echoed into
  HTML), *Stored* (DB payload such as a support ticket or
  blind XSS firing in an internal admin log viewer), and
  *DOM XSS* (`location.hash` written to `innerHTML` — the `#`
  fragment never reaches your server or WAF!).
- **Context-aware output encoding:** Browsers run nested
  parsers (HTML → Attribute → URL / CSS / JS). Encode
  innermost-first for each context (OWASP Java Encoder):
  HTML body (`& < > " '`), always-quoted attributes, JS
  literals (`\xHH`), CSS escapes, and **URL scheme allowlist**
  (`http`, `https`, `mailto` — blocking `javascript:`). Avoid
  inline `th:onclick` completely; bind via `data-*` +
  `addEventListener`. Enforce **Trusted Types**
  (`require-trusted-types-for 'script'`) so raw strings fail
  at DOM sinks (`innerHTML`, `script.src`).

**Strict Nonce-Based Content Security Policy (CSP):** Host
allowlists (`script-src cdn.example.com`) fail ~95% of the
time via JSONP or framework gadgets. Use a per-response
128-bit `SecureRandom` nonce + `'strict-dynamic'` (trusted
scripts propagate trust programmatically; parser-injected
markup does not):

```text
Content-Security-Policy:
  script-src 'nonce-{128b-RAND}' 'strict-dynamic'
             https: 'unsafe-inline';
  object-src 'none'; base-uri 'none'; form-action 'self';
  frame-ancestors 'none';
  require-trusted-types-for 'script'
Cache-Control: no-store
```

- Never cache HTML carrying a nonce (`no-store`), or every
  visitor receives the same nonce. `frame-ancestors 'none'`
  kills **Clickjacking** (supersedes `X-Frame-Options`).

**CORS Misconfigurations:** Cross-Origin Resource Sharing
(CORS) **relaxes** the Same-Origin Policy for *reads* only;
simple `GET`/`POST` requests execute server side effects
*before* the browser checks headers (CORS never replaces CSRF
defenses). When `Access-Control-Allow-Credentials: true`,
browsers reject `Access-Control-Allow-Origin: *`. The lethal
workaround is reflecting the request `Origin` (or Spring's
`allowedOriginPatterns("*")`), granting any site full
authenticated read access. Always match exact origins from a
fixed set, reject `Origin: null`, and emit `Vary: Origin`.

## 4.4 SSRF, Deserialization & JVM-Specific Risks

**Server-Side Request Forgery (SSRF):** An attacker steers
your server's outbound HTTP client (webhooks, URL previews,
PDF generators) to internal targets: AWS/GCP/Azure metadata
`169.254.169.254`, `10.0.0.0/8`, or `127.0.0.1:8080/actuator`.

```text
  Naive URL Check Fails 3 Ways:
  1. DNS Rebinding: t0 evil.com→public (ALLOW)
                    t1 evil.com→169.254.169.254 (CONNECT!)
  2. 302 Redirect: allowed host -> .254 (MLflow CVE)
  3. IP Encodings: 2130706433, 0177.0.0.1, ::ffff:169.254

  Layered SSRF Kill:
  L1 Code: resolve once -> deny private/link-local/CGNAT
           -> connect to PINNED IP (Host hdr), no 302s
  L2 Cloud: enforce IMDSv2 (http_tokens=required PUT)
  L3 Net:  egress proxy/NetworkPolicy blocks .254/RFC1918
```

Test blind SSRF using Out-of-Band (OAST) canaries (Burp
Collaborator / `interactsh`) to observe DNS/HTTP callbacks.

**Java Native Deserialization:** `ObjectInputStream.readObject`
instantiates arbitrary classes named in the byte stream
(`rO0` Base64 magic) and executes `readObject`/`hashCode`
**gadget chains** (e.g., `HashMap → LazyMap → Runtime.exec`,
`ysoserial`) *before* casting to the target type.
- **Fix:** Set JVM-wide `-Djdk.serialFilter=!*` (JEP 290/415;
  the trailing `!*` reject-all is mandatory) plus `maxdepth`/
  `maxbytes` caps. Migrate to non-type-carrying formats
  (Protobuf or typed JSON records).

**Jackson Polymorphic RCE:** Calling `enableDefaultTyping`
(or `activateDefaultTyping` with `LaissezFaireSubTypeValidator`)
lets JSON carry `@class` names to instantiate gadgets. This
also hits `GenericJackson2JsonRedisSerializer` and Spring JMS
converters lacking `setTrustedPackages(...)`.
- **Fix:** Never enable default typing on untrusted edges;
  use closed `@JsonTypeInfo(use = Id.NAME)` on `sealed`
  interfaces or a strict `BasicPolymorphicTypeValidator`.

**Log4Shell & Spring Boot Actuator:**
- **Log4Shell (CVE-2021-44228):** Log4j 2 evaluated `${jndi:`
  lookups inside logged strings (e.g., `User-Agent`), fetching
  LDAP References or serialized objects → RCE. Upgrade Log4j
  (≥2.17+), set `-Dlog4j2.formatMsgNoLookups=true`, and keep
  `-Djdk.serialFilter=!*` to kill serialized JNDI tails.
- **Actuator Exposure:** `exposure.include=*` exposes `/env`
  (secrets) and `/heapdump` (live JVM memory with `Bearer`
  tokens). Expose only `health,info` and bind management to a
  non-routed port (`management.server.port=9090` on loopback).

## 4.5 API Security & Safe File / Parser Handling

APIs strip away browser rendering defaults: every object is
addressable by ID, every field serializes, and 99% of attack
traffic carries valid credentials.

| API Risk | Failure Pattern | Structural Kill |
|---|---|---|
| **BOLA / IDOR** | `GET /orders/{id}` checks AuthN, not owner | Scoped query + RLS + `404` |
| **BFLA** | `DELETE /admin/u` misses role check | `@PreAuthorize` on service |
| **BOPLA** | JSON binds to JPA `@Entity` (`role:ADMIN`) | Immutable `record` DTOs |
| **GraphQL DoS** | Deep cycles, alias batching (10k OTPs/call) | Depth/cost caps + safelist |

- **BOLA / IDOR (API1 — #1 real API breach):** UUIDs slow
  brute-force sweeps but leak via search, logs, webhooks, and
  exports. Enforce ownership on nested paths
  (`/orders/{id}/notes/{noteId}` via SQL join), request
  bodies, and batch arrays.
- **BFLA (API5):** Put authorization on service methods, not
  URL patterns (survives servlet path-matching bugs,
  `X-HTTP-Method-Override`, and Kafka/cron callers).
- **Mass Assignment (API3):** Ban `@Entity` in controllers
  via ArchUnit; use Java `record` DTOs (canonical constructor
  is a compile-time allowlist) and `JsonNullable` for PATCH.
- **GraphQL & Rate Limiting:** Disable introspection *and*
  field suggestions (`Did you mean...` leaks schema). Enforce
  `MaxQueryDepthInstrumentation`, `MaxQueryComplexity`, alias
  caps, or a build-time **persisted query safelist** (not open
  APQ). Rate-limit by **work cost** (token bucket / GCRA via
  Redis, not per-pod memory) across global, per-tenant,
  per-user, and concurrency tiers; return `429` + `Retry-After`
  cheaper than `200`.

**File Handling & Parser Security:** A file is a program for
a complex C/JVM parser.

```text
  7-Gate Safe Upload Pipeline
  ───────────────────────────────────────────────────────
  1. Edge:       authn, rate limit, hard body cap
  2. Multipart:  cap part count (10), header (8KB), size
  3. Identity:   inspect bytes (Tika, NO filename hint)
                 → strict allowlist + derived extension
  4. Quarantine: random UUID key in private S3 bucket
                 (use S3 POST policy content-length-range)
  5. Inspect:    clamd INSTREAM + YARA (limit hit = FAIL)
  6. Transform:  sandboxed worker (non-root, ro-rootfs,
                 no egress, libvips) re-encodes/rasterises
  7. Serve:      separate domain (usercontent-acme.net),
                 signed URL (300s), nosniff, attachment,
                 CSP: default-src 'none'; sandbox
```

- **XXE & Billion Laughs:** XML Document Type Definitions
  (DTDs) read local files (`file:///etc/passwd`), trigger
  SSRF, or expand exponentially (`s0 · k^n` → GBs from 1 KB).
  Disable DTDs globally via `-Djdk.xml.dtd.support=deny`
  (JDK 22+) or `disallow-doctype-decl = true` per JAXP factory
  (`FEATURE_SECURE_PROCESSING` alone does NOT stop XXE).
- **Path Traversal & Zip Slip:** Archive entries named
  `../../../../etc/cron.d/x` or symlinks escape extraction
  roots. Resolve `root = dest.toRealPath()`, normalize
  `out = root.resolve(entry).normalize()`, assert
  `out.startsWith(root)`, and reject symlinks/absolute paths.
- **Decompression & Pixel Bombs:** DEFLATE reaches `1032:1`;
  overlapping single-layer zips expand 46 MB → 4.5 PB; a
  60 KB 50k×50k PNG expands to 10 GB RGBA. Never trust
  `ZipEntry.getSize()` — count actual bytes read, cap entries,
  ratio (`100:1`), nesting depth (`0`), and check image
  dimensions via `ImageReader` before allocating pixels.
- **Polyglot Uploads & SVG XSS:** Files valid as both GIF+HTML
  or GIF+ZIP pass magic-byte checks; SVG is executable XML/DOM.
  **Re-encoding** (pixel decode → fresh PNG/WebP) destroys
  polyglot payloads, and serving user content from a **separate
  registrable domain** (zero session cookies) downgrades any
  residual parser or sanitizer bypass to zero-value self-XSS.

---

# Module 5: Supply Chain, Secrets, Cloud IAM & Infrastructure Defense

## 5.1 Software Supply Chain Security

Application security defends a 1:1 surface (one bug, one
service). Supply chain attacks flip the economics to 1:N:
compromising one upstream maintainer or Continuous Integration
(CI) runner poisons thousands of downstream builds before a
single Common Vulnerabilities and Exposures (CVE) entry
exists. Transport Layer Security (TLS) authenticates the
registry channel, never the artifact's origin.

| Vector | Attack Mechanism | Structural Control |
|---|---|---|
| Dep confusion | Public `99.99.99` beats internal | Scoped `.npmrc`, repo routing |
| Typosquat / slop | Lookalike or LLM-hallucinated pkg | Lockfile hashes + allowlist |
| Maintainer hijack | Stolen token → `preinstall` worm | OIDC publish + 14d cooldown |
| CI runner RCE | `pull_request_target` + PR head | Split build & sign jobs |
| Mutable tag swap | Rewrite `@v4` action tag to evil | Pin 40-hex commit SHA |

Two GitHub Actions footguns dominate real audits:
- **`pull_request_target` trap:** Checking out an untrusted
  fork's head inside `pull_request_target` executes attacker
  code with write tokens and repository secrets.
- **Template shell injection:** Writing
  `${{ github.event.pull_request.title }}` inside `run:` lets
  a crafted PR title execute shell commands; always pass via
  an `env:` variable instead.

**Pinning Actions & Dependencies:** Never reference Actions by
mutable tags (`@v4`); pin full 40-hex commit SHAs (`uses:
actions/checkout@11bd719... # v4.2.2`). Enforce a 7–14 day
release cooldown in Renovate (`minimumReleaseAge: "14 days"`)
and `npm ci --ignore-scripts` so self-replicating registry
worms are unpublished before your pipeline pulls them.

**SLSA v1.1 (Supply-chain Levels for Software Artifacts):**
Provenance answers *how* an artifact was built, not whether
its code is bug-free. Build **L1** generates provenance; **L2**
signs it from a hosted build platform; **L3** runs each build
in an ephemeral, isolated environment where tenant build steps
can never reach signing keys (defeating persistent builder
implants like SolarWinds SUNSPOT).

**Sigstore / Cosign Keyless Signing & Verification:** Instead
of managing long-lived Pretty Good Privacy (PGP) keys, Sigstore
mints ephemeral keys via OpenID Connect (OIDC), binds them to a
10-minute **Fulcio** certificate, and records the timestamped
signature in **Rekor**, an immutable Merkle transparency log.

```text
  GitHub Actions CI (ephemeral runner, OIDC token)
        │  1. Generate in-memory ECDSA keypair (sk, pk)
        ▼
  Fulcio CA (validates OIDC claims: repo, workflow, ref)
        │  2. Issues 10-min X.509 cert binding identity
        ▼
  CI signs image digest with sk, then DESTROYS sk
        │  3. Appends (digest, sig, cert) to log
        ▼
  Rekor Transparency Log (append-only Merkle tree)
        │  4. Returns signed inclusion proof (bundle)
        ▼
  Cluster Admission (Kyverno / policy-controller)
     Verifies cert + Rekor timestamp + identity + issuer
     Mutates image tag → @sha256:digest (closes TOCTOU)
```

Always pass both `--certificate-identity-regexp` and
`--certificate-oidc-issuer` to `cosign verify`—omitting them
accepts any random signer on the internet. Generate a Software
Bill of Materials (**SBOM**) in **CycloneDX** or **SPDX** from
the *resolved build/binary* (never just `pom.xml`), and attach
it plus SLSA v1.1 provenance as signed **in-toto** attestations
to satisfy EU Cyber Resilience Act (CRA) and enterprise audits.

## 5.2 Dependency & Container Image Hardening

A container is a host-kernel process wrapped in namespaces,
control groups (`cgroups`), and `seccomp`—not a virtual machine.
Every file deleted in a later `RUN rm` layer still exists in
the lower image layer blobs in your registry.

- **Multi-stage builds:** Compile with a full JDK/SDK image in
  stage 1 (and run `jlink` for a custom JVM runtime), then copy
  *only* the compiled JAR/binary into a minimal runtime stage.
- **Minimal bases:** Prefer **Distroless** or **Chainguard /
  Wolfi** (glibc-based, 0 shell, 0 package manager, continuous
  CVE rebuilds) over `debian` (hundreds of OS CVEs) or Alpine
  `musl` (which causes JVM thread-stack and malloc surprises).
- **Hardened runtime spec:** Numeric `USER 65532:65532` (so
  kubelet's `runAsNonRoot: true` succeeds without reading
  `/etc/passwd`), `readOnlyRootFilesystem: true` with an
  in-memory `/tmp` `emptyDir` (`-Djava.io.tmpdir=/tmp`),
  `allowPrivilegeEscalation: false` (`no_new_privs`),
  `capabilities: drop: ["ALL"]`, and `hostUsers: false` (user
  namespaces mapping container UID 0 to an unprivileged host
  UID).

**Triage Funnel (Beating CVE Scanner Fatigue):** Common
Vulnerability Scoring System (CVSS) measures abstract severity,
not deployment risk—sorting by CVSS alone wastes ~94% of
patching effort on unreachable bugs. Combine four signals in
Trivy/Grype (`--ignore-unfixed`, diff-only CI gates):

1. **CISA KEV (Known Exploited Vulnerabilities):** Hard P0 gate
   if present and reachable (or reachability unknown).
2. **EPSS (Exploit Prediction Scoring System):** Daily 30-day
   exploitation probability (`≥ 0.10` + reachable → P1).
3. **Call-graph reachability:** Filters ~90% of transitive Java
   noise (keep carve-outs for KEV and request-path parsers).
4. **OpenVEX (Vulnerability Exploitability eXchange):** Record
   machine-readable, auditable `not_affected` justifications
   with `--vex` instead of silent ignore files.

For Kubernetes Role-Based Access Control (RBAC) closure
(`create pods` = `get secrets`, `automountServiceAccountToken:
false`), Pod Security Admission, and Falco/Tetragon eBPF
runtime detection, see the
[Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md).
For Linux capabilities, `seccomp`, Landlock, and SEV-SNP/TDX
confidential VMs, see
[OS Fundamentals Ch 16–17](../os-fundamentals/05-isolation-time-and-tracing/16-boot-ipc-and-linux-security-primitives.md).

## 5.3 Secrets Management

Expected loss from a credential is `E[loss] = P_leak × T_valid
× B`. Encryption at rest and `.gitignore` only nudge `P_leak`;
replacing a 3-year static password (`26,280 h`) with a 1-hour
dynamic lease cuts validity window `T_valid` by **26,000×**.

**Why `.env`, Git, and K8s Env Vars Leak:** Git is append-only;
force-pushing leaves leaked blobs fetchable by commit SHA and
forever in forks, while scraping bots abuse leaked cloud keys
within minutes. Environment variables leak via `/proc/1/environ`,
child-process inheritance, `kubectl describe`, JVM heap dumps,
and Actuator `/env`—and `System.getenv()` is immutable in a
running JVM, preventing live rotation. Plain Kubernetes
`Secret` objects are merely Base64-encoded in `etcd` until
envelope encryption (KMS v2) is enabled.

**Secret-Zero Bootstrap (Workload Identity):** Never ship a
static bootstrap token to authenticate to your vault. Use
platform attestation—Kubernetes projected ServiceAccount JSON
Web Tokens (JWTs) with an explicit `audience: vault` (never the
API server audience), AWS EKS Pod Identity / IAM Roles for
Service Accounts (IRSA), or SPIFFE/SPIRE—because a signed
attestation verified against a public JWKS is not a secret.

**Dynamic Secrets & Zero-Downtime Rotation:** HashiCorp Vault /
OpenBao mints a unique, short-lived Postgres role per pod
(`default_ttl=1h`) and auto-revokes it on expiry or pod exit,
turning DB audit logs into exact pod attribution. Beware
Little's Law (`L = λ · W`): a crash-looping 60-pod deployment
can generate 10,000+ live DB roles/hour unless you cap Vault's
`max_open_connections` and revoke on `preStop`.

On the JVM, `HikariDataSource` captures credentials at startup.
To satisfy the rotation invariant `C(t) ⊆ A(t)` (client creds
always remain a subset of accepted server creds—e.g. AWS
Secrets Manager alternating-user rotation or Vault leases),
reload live on `SecretLeaseCreatedEvent`:

```java
HikariConfigMXBean cfg = ds.getHikariConfigMXBean();
cfg.setPassword(newPassword);       // future conns
ds.getHikariPoolMXBean().softEvictConnections();
```

**Layered Secret Scanning:** Entropy-only scanners suffer ~4%
precision due to base-rate noise (UUIDs, SHAs). Layer fast
pre-commit `gitleaks protect --staged`, non-bypassable
server-side **GitHub Push Protection**, and weekly
`trufflehog --only-verified` (live provider API checks → ~100%
precision). When a secret leaks: **rotate/revoke first**,
verify `401`, audit CloudTrail, and purge Git history last.

## 5.4 Cloud IAM & Least Privilege

In cloud accounts, the policy evaluation engine *is* the
network perimeter. An SSRF reaching the EC2 Instance Metadata
Service (IMDS) yields either one S3 prefix or full account
takeover depending entirely on IAM policy closure.

```text
  AWS API Request (Principal, Action, Resource, Context)
        │
        ▼
  [0] Explicit DENY in ANY policy? ──yes──► DENY (stop)
        │ no
        ▼
  [1] Org SCP & RCP both ALLOW?    ──no───► DENY
        │ yes
        ▼
  [2] Resource Policy ALLOWS?      ──yes──► Direct User/
        │ no                                Session ARN
        ▼                                   bypasses [4]!*
  [3] Identity Policy ALLOWS?      ──no───► Implicit DENY
        │ yes
        ▼
  [4] Permissions Boundary AND
      Session Policy both ALLOW?   ──no───► DENY
        │ yes
        ▼
      ALLOW   (*only Explicit Deny caps direct session
                resource grants; KMS/Trust need explicit)
```

- **Permissions Boundaries & SCPs/RCPs:** Grants union; ceilings
  intersect. A **Permissions Boundary** caps one IAM role (ideal
  for delegating `iam:CreateRole` to app teams—always add an
  explicit `Deny` blocking edits to the boundary policy itself).
  **Service Control Policies (SCPs)** cap all principals in an
  account (e.g., deny `cloudtrail:StopLogging`, deny non-approved
  regions, deny `ec2:RunInstances` without IMDSv2). **Resource
  Control Policies (RCPs)** cap all resources regardless of
  caller, completing the org data perimeter (`aws:PrincipalOrgID`
  + `aws:ResourceOrgID`).
- **Privilege Escalation & Confused Deputy:** Audit transitive
  IAM graphs with **PMapper** / Cloudsplaining. Classic paths:
  `iam:PassRole` + `lambda:CreateFunction` (or `ec2:RunInstances`)
  runs attacker code as a higher-privileged role—always scope
  `PassRole` to specific role ARNs plus `iam:PassedToService`.
  For third-party cross-account `sts:AssumeRole` trust policies,
  require a vendor-generated **`sts:ExternalId`** (using exact
  `StringEquals`, never wildcards) to stop confused-deputy
  attacks; for AWS services, pin `aws:SourceArn` +
  `aws:SourceAccount`.
- **Short-Lived Sessions Over Static Keys:** Eliminate `AKIA`
  long-lived IAM user keys in favor of AWS Security Token
  Service (**STS**) temporary sessions (`ASIA`), OIDC CI
  federation (`repo:org/app:environment:prod`), and **IMDSv2**
  (`HttpTokens: required`, hop limit `1`). Derive least privilege
  from observed CloudTrail telemetry via **IAM Access Analyzer**
  and enforce `CheckNoNewAccess` in Terraform/CDK CI.

---

# Module 6: Secure SDLC, Spring Security, Detection, IR & Compliance

## 6.1 Security for Java & Spring Boot

Spring Security runs a fixed-order servlet filter pipeline on
every request. Most production Spring bugs come from inherited
defaults, filter ordering, or bypassed Aspect-Oriented
Programming (AOP) proxies—not missing libraries.

```text
  HTTP Request → StrictHttpFirewall (blocks %2F, ;, ..)
        │
        ▼
  FilterChainProxy (picks FIRST matching @Order chain)
   1. SecurityContextHolderFilter (lazy load; save)
   2. HeaderWriterFilter (HSTS, XFO, CSP, nosniff)
   3. CorsFilter (answers OPTIONS preflight BEFORE AuthN!)
   4. CsrfFilter (rejects 403 BEFORE AuthN)
   5. AuthN Filter (BearerToken / Form / Basic)
   6. ExceptionTranslationFilter (wraps #7: 401 vs 403)
   7. AuthorizationFilter (authorizeHttpRequests, LAST)
        │
        ▼
  DispatcherServlet → AOP Proxy (@PreAuthorize) → Repo
```

- **Filter Chain Rules:** Put narrowest `securityMatcher` at
  lowest `@Order`, end every chain with
  `.anyRequest().authenticated()` or `.denyAll()` (never
  `permitAll()`), and prefer `permitAll()` over `web.ignoring()`
  (which skips security headers and `StrictHttpFirewall`). For
  OAuth2 JWT resource servers, set `jwt.audiences` explicitly
  (omitting `aud` allows cross-service token replay) and verify
  `ROLE_` (`hasRole`) vs `SCOPE_` (`hasAuthority`) mapping.
- **Method Security (`@PreAuthorize`) Traps:** AOP proxies
  silently fail open on four patterns: **self-invocation**
  (`this.delete()` inside the same bean), `private`/`static`/
  `final` methods, objects created with `new`, and interface
  proxy mismatches. Push Broken Object Level Authorization
  (BOLA) ownership checks into repository queries (`WHERE
  owner_id = :actor`) rather than `@PostFilter`, which fetches
  every row and breaks pagination.
- **Explicit DTO Mapping & Safe Queries:** Never bind
  `@RequestBody` onto a JPA `@Entity` (mass assignment); use
  immutable Java `record` command DTOs with Bean Validation
  (`@Valid`, `@Size`, `@Pattern`) and
  `spring.jackson.deserialization.fail-on-unknown-properties=true`.
  Allowlist `Sort`/`Pageable` column names via a static `Map`
  because `ORDER BY` cannot use bind parameters.
- **CSRF & CORS:** Disable CSRF *only* on stateless bearer-only
  chains (prove with a cookie-only `curl` returning `401`); keep
  `csrf.spa()` or defaults on cookie-authenticated chains.
  Configure `http.cors(withDefaults())` so `CorsFilter` handles
  unauthenticated `OPTIONS` preflights ahead of authentication.
- **Jackson, JVM Serialization & SSRF:** Never enable Jackson
  `enableDefaultTyping()` or untrusted `@JsonTypeInfo`. Block
  Java native deserialization gadgets globally with
  `-Djdk.serialFilter=maxdepth=10;maxarray=1000;maxrefs=1000;!*`
  (the trailing `!*` rejects all unmatched classes; note JDK 24+
  permanently disabled the legacy Security Manager). On Spring
  Boot 4.1+, register `InetAddressFilter.externalAddresses()`
  to block outbound SSRF to RFC 1918 and `169.254.169.254`.
- **Locking Down Actuator & Errors:** Bind Actuator to an
  internal-only port (`management.server.port=9090`, never on
  public ingress), set `exposure.include=health,info,prometheus`,
  `access.default=read-only`, keep `heapdump` at `access=none`
  (live passwords/JWTs sit in RAM), and set
  `server.error.include-message=never` to prevent SQL/schema
  leaks.

## 6.2 Secure SDLC & Automated Testing

Human security review (~1.3 AppSec engineers per 100 devs)
cannot scale linearly with pull request volume. Blocking PRs on
noisy scanners depletes developer trust—at 5% precision, 77% of
engineers abandon the tool after five straight false positives.
**Match blocking power strictly to precision and latency:**

| Technique | Tools | CI Placement | Gate Mode |
|---|---|---|---|
| Secret scan | Gitleaks, Push Prot | Pre-commit / push | **Block** (~99%) |
| SAST | Semgrep, CodeQL | PR diff / nightly | Comment / Ledger |
| SCA | Trivy, OSV-Scanner | PR delta + daily | **Block** KEV/new |
| DAST / Fuzz | ZAP, Jazzer, jqwik | Staging / nightly | Ticket + Regress |

- **SAST (Static Application Security Testing):** Run diff-only
  on PRs (< 5 min) and full scans nightly. Maintain a per-rule
  precision ledger (`≥ 0.9` blocks, `0.4–0.9` comments, `< 0.1`
  disabled), model custom sanitizers, and pair with zero-FP
  **ArchUnit** and **Error Prone** rules (e.g., banning
  `@Entity` returns from controllers or `ObjectInputStream`).
- **SCA (Software Composition Analysis):** Gate PRs on the
  *delta* (new reachable, fixable CVEs), not inherited backlog;
  track stock with KEV/EPSS SLAs.
- **DAST (Dynamic Application Security Testing):** Drive OWASP
  ZAP or Schemathesis from your OpenAPI spec with multi-role
  credentials (replay User A's requests as User B to catch
  BOLA) and measure endpoint coverage with JaCoCo.
- **Fuzzing:** Use coverage-guided fuzzers (**OSS-Fuzz**,
  **Jazzer** `@FuzzTest`) on parsers, regexes, and
  deserializers nightly; Jazzer's JVM sanitizers catch SQLi,
  SSRF, JNDI, SpEL, ReDoS, and `StackOverflowError`, committing
  crashing inputs as fast unit-test regressions on every PR.

## 6.3 Security Logging, Detection & Incident Response

Collecting logs is a storage decision; detection is a modeling
decision. Route only streams queried by active detections (~3%)
to hot Security Information and Event Management (**SIEM**)
tiers (90 days) and send the rest to Parquet object-storage
lakes (13+ months, ~40× cheaper). Emit structured JSON
(**OCSF** or **ECS**) so encoder escaping neutralizes CWE-117
log injection—SLF4J's `log.info("u={}", user)` does **not**
escape `\r\n` newlines or ANSI control codes.

- **Log:** AuthN failures, **authZ denials AND sensitive
  allows** (recording `actor.tenant_id` alongside
  `target.tenant_id` turns silent BOLA scraping into a 1-line
  detection), IAM/role/policy edits, refresh-token reuse, and
  CloudTrail `AccessDenied` + S3 data events (off by default!).
- **NEVER Log:** Passwords, raw JWTs/session cookies (log `jti`
  or KMS-keyed `HMAC-SHA256(k, session_id)`), Primary Account
  Numbers (PANs)/CVVs, or raw Personally Identifiable
  Information (PII). Wrap secrets in a `Secret<T>` type whose
  `toString()` returns `"Secret[**]"`—pipeline regex redaction
  fails open.
- **Detection-as-Code:** Store portable **Sigma** rules in Git
  with CI true-positive and benign JSON fixtures. Beat base-rate
  alert fatigue by scoping populations (admin logins vs all
  logins) and preferring zero-FP **invariants**: rotated refresh
  token reuse, `SelfSubjectRulesReview` from workload pods,
  EC2 creds used outside AWS, and unique **canary tokens**.

**Incident Response (IR) & Volatile Evidence:** Median attacker
initial-access handoff is now measured in seconds. Never reboot
or `kubectl delete pod` a compromised workload first—per **RFC
3227**, rebooting wipes RAM, active C2 sockets, decrypted
payloads, JVM heaps, and unlinked `/proc/<pid>/exe` binaries.

```text
  Alert → Triage & Declare (IC owns state; never types!)
        │
        ▼
  [1] PRESERVE EVIDENCE (volatile → stable; hash SHA-256)
      • K8s: kubectl debug --target (jcmd heap/threads)
        or Kubelet Checkpoint API (CRIU container dump)
      • EC2: AVML RAM dump via SSM BEFORE network isolate!
        Then EBS snapshot → separate forensic AWS account
        │
        ▼
  [2] CONTAIN (ladder: block C2 → revoke session → isolate
      SG → disable identity) ◄── loop back to SCOPE until
        │                      full blast radius is known
        ▼
  [3] ERADICATE (top-down cred rotation: Tier 0 IdP/KMS/
      krbtgt×2 → Tier 1 IAM/OAuth → Tier 2 DB/API → Tier 3
      sessions; password reset ≠ session revocation!)
        │
        ▼
  [4] RECOVER (clean-room identity, verify offline backups
      from pre-dwell date, rebuild hosts—never "clean")
        │
        ▼
  [5] BLAMELESS POSTMORTEM (two-track adversary/defender
      timeline; track Eliminate/Prevent vs weak Educate)
```

## 6.4 Compliance for Engineers & 60-Second Cheat Sheet

Compliance is a claims-and-evidence system. Convert manual
human controls into configuration-grade controls whose CI/cloud
queries emit hashed, weekly evidence into an S3 Object-Locked
bucket in a separate account—write the control once and map it
across frameworks.

| Framework | Core Risk / Scope | Concrete Engineering Control |
|---|---|---|
| **SOC 2** | Trust criteria (Type II) | Full-population Git/cloud API queries (beats `3/n` sampling) |
| **PCI-DSS** | Cardholder Data (v4.0.1) | PSP iframe tokenization (irreversible), never store CVV, keyed HMAC PAN |
| **ISO 27001** | ISMS control loop | Statement of Applicability YAML in Git + continuous drift reconcile |
| **GDPR** | Personal data & rights | Schema `@PersonalData` basis, 72h breach query, **crypto-shredding** |

- **PCI-DSS Scope Reduction:** Scope follows possession. Route
  card numbers straight from browser iframe to a Payment Service
  Provider (PSP) or EMVCo network-token vault so your backend
  never touches PANs (format-preserving encryption with your own
  key does *not* reduce scope). Never use unsalted SHA-256 on
  PANs—a single GPU brute-forces the `~10¹²` valid Luhn space in
  under a minute; use KMS-backed keyed HMAC.
- **GDPR Right to Erasure (Art. 17):** Deleting from primary
  tables leaves copies in immutable backups. Encrypt subject
  records with a random per-subject Data Encryption Key (DEK)
  wrapped by KMS—deleting the DEK (**crypto-shredding**) makes
  all copies undecryptable at once (pair with a restore-time
  suppression journal and audit derived plaintext caches/logs).

### 60-Second Security Mastery Cheat Sheet

1. **Threat-model boundaries, not features:** Every trust
   crossing must authenticate the caller, authorize the *object*
   (not just the route), and fail closed.
2. **Use boring authenticated crypto:** AES-256-GCM / ChaCha20
   via KMS envelope encryption, Argon2id for passwords, TLS 1.3
   with verified hostnames—never invent primitives or unsalted
   hashes.
3. **Shrink credential lifetime `T_valid`:** Replace static
   `AKIA` keys and `.env` passwords with Workload Identity OIDC
   and 1-hour dynamic Vault leases (`HikariCP` live eviction).
4. **Enforce supply-chain provenance at admission:** Pin GitHub
   Actions by 40-hex SHA, enforce 14-day update cooldowns, sign
   SLSA v1.1 + CycloneDX SBOMs via Sigstore, and verify digests
   at cluster admission.
5. **Triage CVEs by exploitability, not CVSS:** Ship distroless
   non-root read-only containers; gate on CISA KEV + EPSS +
   reachability + OpenVEX rather than raw scanner noise.
6. **Lock down cloud IAM & Spring defaults:** Explicit Deny and
   SCPs/RCPs beat grants; scope `iam:PassRole` and require
   `sts:ExternalId`; pin Spring JWT `aud`, record DTOs,
   `jdk.serialFilter=…;!*`, and internal-only Actuator ports.
7. **Shift capability left, alert on invariants:** Block CI only
   on ~100%-precision gates; emit structured JSON logs with
   tenant IDs (never raw tokens) and page on zero-FP invariants
   (refresh reuse, canary tokens, backup deletion).
8. **Preserve before containing, rotate top-down:** Snapshot
   volatile RAM/container checkpoints before isolating; rotate
   Tier 0 roots before Tier 2 leaves; turn compliance into
   automated, Object-Locked evidence queries.

---

**Index:** [Reading Docs](README.md) | **Related:** [OS Fundamentals Ch 16–17](../os-fundamentals/05-isolation-time-and-tracing/16-boot-ipc-and-linux-security-primitives.md) · [Networking Masterclass](04-networking-engineering-masterclass.md) · [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md)
