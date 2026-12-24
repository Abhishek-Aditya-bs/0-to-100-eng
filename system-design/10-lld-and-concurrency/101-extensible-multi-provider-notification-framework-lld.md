# Design an Extensible Multi-Provider Notification Service Framework (Fallback & Retries)

> **Target Context:** Design Patterns, Concurrency & Low-Level Design (Walmart, Salesforce, JPMorgan Chase)

---

## 1. Problem Overview, Core Tensions & Contrast with HLD #77

A Notification Framework is an in-process, library-grade orchestration engine embedded inside backend services (checkout, fraud, identity, CRM) to dispatch transactional and promotional messages across multiple channels (Email, SMS, Push, and future channels like WhatsApp or Slack) backed by multiple third-party vendors (SendGrid, AWS SES, Twilio, Vonage, FCM, APNs). Rather than letting every feature team hardcode vendor SDKs, retry loops, and `if/else` channel switches, the framework centralizes cross-cutting policies—validation, deduplication, rate limiting, Do-Not-Disturb (DND), templating, retries, circuit breaking, and provider fallback—behind clean, extensible OOP contracts.

> **LLD #101 vs. HLD #77 (Distributed Notification System):** HLD #77 focuses on cross-datacenter Kafka partitioning, user preference databases, horizontal worker autoscaling, and millions of QPS. **LLD #101 zooms inside a single service JVM/process:** how to structure classes, SOLID interfaces, composable patterns, lock-free concurrency primitives, and bounded thread pools so adding a new channel takes zero edits to core logic and a flaky SMS vendor can never starve OTP delivery.

Three core engineering tensions govern this low-level design:

1. **Zero-Touch Extensibility vs. Policy Consistency (OCP vs. DRY):** Adding WhatsApp or a new SMS aggregator must require zero changes to the core orchestrator, yet every new provider must automatically inherit deduplication, DND checks, circuit breaking, jittered retries, and audit callbacks.
2. **Aggressive Resilience vs. Cascading Failure (Retry Storms & Latency Budgets):** Naive retries with `Thread.sleep()` pin worker threads, amplify traffic against a struggling vendor, and exhaust caller timeouts before the fallback provider even gets a turn.
3. **High Concurrency vs. Fault & Priority Isolation:** A 50,000-message marketing email campaign or a hanging Twilio socket must never block a 200ms fraud alert or 2FA OTP running inside the same process.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Channel & Multi-Provider Dispatch:** Support Email, SMS, and Push out of the box, with ordered multi-provider chains per channel (e.g., `SMS: [Twilio -> Vonage]`, `Email: [SendGrid -> AWS SES]`).
2. **Pluggable Pre-Send Pipeline:** Execute ordered, short-circuitable pre-send steps—`Validation -> Deduplication -> RateLimit -> DND/Preference -> TemplateRenderer`—before touching any network provider.
3. **Intelligent Retries & Provider Fallback:** Retry only transient vendor errors with exponential backoff + full jitter; fail fast on permanent errors; automatically fail over to the next healthy provider when retries exhaust or a circuit trips.
4. **Delivery Lifecycle Callbacks:** Emit structured lifecycle events (`DISPATCHED`, `RETRIED`, `FALLBACK_TRIGGERED`, `SUCCEEDED`, `FAILED`, `SUPPRESSED`) to pluggable listeners for metrics, audit logging, and DLQ capture.
5. **Open/Closed Extensibility:** Support registering new channels (e.g., WhatsApp, Slack), custom interceptors, and custom retry/routing strategies without modifying core orchestrator classes.

### Non-Functional Requirements (Concurrency & Design SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Non-Blocking Execution** | `sendAsync()` returns a `CompletableFuture<NotificationResult>` immediately (`< 1ms` caller overhead); **zero `Thread.sleep()`** on worker threads during retry backoff. |
| **Thread Safety & Contention** | Circuit breaker state transitions, sliding failure windows, and deduplication checks must be **lock-free or finely scoped** to avoid global mutex bottlenecks. |
| **Priority Isolation (Bulkheads)** | `CRITICAL` notifications (OTP/Fraud) must have dedicated execution capacity that `BULK` traffic cannot starve. |
| **Bounded Resource Footprint** | Bounded queues and explicit backpressure (`RejectedExecutionException`); end-to-end **deadline propagation** caps total latency across retries + fallbacks. |
| **Testability** | Inject a monotonic `Clock` / `NanoTimeSource` and `Random` source so backoff, circuit recovery, and DND windows are 100% deterministic in unit tests. |

### Out of Scope
- Distributed cross-node Kafka ingestion, persistent user preference DB schemas, and multi-region message storage (covered in HLD #77).
- Vendor HTTP SDK wire-protocol serialization details (abstracted behind `ChannelProvider` adapters).
- Interactive two-way chat state machines or delivery receipt webhook HTTP servers.

---

## 3. Core Entities, Key Interfaces & ASCII Class Diagram

Clean LLD separates **immutable data carriers** (value objects), **behavioral contracts** (narrow interfaces following Interface Segregation), and **orchestration/resiliency decorators**.

### Core Domain Models & Contracts
- **`NotificationRequest` (Immutable, via Builder):** Carries `requestId`, `idempotencyKey`, `recipientId`, `recipientAddress`, `channelType` (extensible value object—not a closed `enum`!—so new channels don't break OCP), `priority` (`CRITICAL`, `STANDARD`, `BULK`), `templateId`, `templateParams`, `renderedBody`, `metadata`, and `deadlineNanos`.
- **`NotificationResult` (Immutable Value Object):** Carries `requestId`, `status` (`SENT`, `SUPPRESSED`, `FAILED`), `providerId`, `externalMessageId`, `attemptCount`, `error` (`DeliveryError`), and `latencyMs`.
- **`DeliveryError` & `ErrorCategory`:** Normalizes vendor-specific exceptions (Twilio `20429`, SendGrid `503`, FCM `UNREGISTERED`) into canonical categories: `TRANSIENT` (retryable, counts toward circuit breaker), `RATE_LIMITED` (retryable with optional `retryAfterMs`), and `PERMANENT` (fail-fast, never retried, never trips breaker).
- **`ChannelProvider` (Strategy Interface):** Single responsibility—send one rendered request through one vendor (`providerId()`, `channel()`, `sendAsync(req)`).
- **`PreSendInterceptor` (Chain of Responsibility Interface):** Inspects/transforms a `DispatchContext` and either delegates to `InterceptorChain.proceed(ctx)` or short-circuits with a `NotificationResult`.
- **`DeliveryEventListener` (Observer Interface):** Receives immutable `DeliveryEvent` notifications for observability, compliance auditing, and DLQ persistence.

### ASCII Class Diagram

```text
                   +---------------------------------------+
                   |         NotificationDispatcher        |
                   +---------------------------------------+
                   | - interceptorChain: PreSendInterceptor|
                   | - registry: ChannelProviderRegistry   |
                   | - bulkheads: Map<Priority, Executor>  |
                   | - listeners: CopyOnWriteArrayList     |
                   +---------------------------------------+
                   | + sendAsync(req): CompletableFuture   |
                   +---+---------------+---------------+---+
                       |               |               |
       runs before     |               | resolves      | notifies
       dispatch        v               v               v
      +------------------+  +--------------------+  +----------------------+
      |PreSendInterceptor|  |  ChannelProvider   |  |DeliveryEventListener |
      |  <<interface>>   |  |   <<interface>>    |  |    <<interface>>     |
      +------------------+  +--------------------+  +----------------------+
      |+intercept(ctx,n) |  |+providerId(): Str  |  |+onEvent(DeliveryEvt) |
      +--------+---------+  |+channel(): Channel |  +----------------------+
               ^            |+sendAsync(req): CF |
               |            +---------+----------+
      [Validation -> Dedup]           ^
      [RateLimit -> DND]              | implements / wraps
      [TemplateRenderer]     +--------+-----------------------+
                             |                                |
                 +-----------+-----------+        +-----------+-----------+
                 |   Concrete Providers  |        |  Resiliency Decorators|
                 |  (Strategy Leaves)    |        |  (Wrap Any Provider)  |
                 +-----------------------+        +-----------------------+
                 | SendGridEmailProvider |        | CircuitBreakerProvider|
                 | SesEmailProvider      |        | RetryingProvider      |
                 | TwilioSmsProvider     |        | FallbackProviderChain |
                 | FcmPushProvider       |        | (Composite/Chain)     |
                 +-----------------------+        +-----------------------+
```

> **Why `ChannelType` is a Value Object (`record ChannelType(String name)`) instead of an `enum`:** In Java, an `enum` is closed—adding `WHATSAPP` or `SLACK` forces editing and recompiling the core module. Modeling `ChannelType` as a validated value object with standard constants (`ChannelType.EMAIL`, `ChannelType.SMS`, `ChannelType.PUSH`) allows downstream teams to declare `ChannelType.of("WHATSAPP")` with **zero edits** to core framework code.

---

## 4. Design Patterns Showcase (SOLID in Action)

A common LLD anti-pattern is an inheritance explosion (`RetryingCircuitBreakingTwilioSmsProvider extends AbstractSmsProvider`). That violates Composition over Inheritance and forces duplicating retry logic across every vendor. Instead, five classic GoF patterns compose orthogonally:

| Pattern | Framework Component | Exact Problem Solved & SOLID Principle |
| :--- | :--- | :--- |
| **Strategy + Registry** | `ChannelProvider` + `ChannelProviderRegistry` | Decouples channel dispatch from vendor SDKs. Registry maps `ChannelType -> ProviderPipeline` at startup/runtime (**DIP + OCP**). |
| **Chain of Responsibility** | `PreSendInterceptor` pipeline (`Validate -> Dedup -> RateLimit -> DND -> Render`) | Breaks monolithic `send()` validation into single-purpose, independently testable stages that can enrich context or short-circuit (**SRP + OCP**). |
| **Decorator** | `CircuitBreakerProvider`, `RetryingProvider` | Attaches retries, circuit breaking, and metrics dynamically around *any* `ChannelProvider` without subclassing (**OCP + Composition**). |
| **Composite / Failover Chain** | `FallbackProviderChain` (implements `ChannelProvider`) | Presents an ordered list of decorated providers `[Primary, Secondary]` as a single `ChannelProvider` to the dispatcher (**LSP**). |
| **Observer** | `DeliveryEventListener` | Decouples dispatch from audit logs, Prometheus counters, webhook notifications, and DLQ publishing (**SRP + DIP**). |
| **Builder** | `NotificationRequest.Builder` | Constructs complex immutable requests with optional metadata, idempotency keys, and SLA deadlines while enforcing invariants at build time. |

### End-to-End Composition Flow

```text
NotificationRequest (Immutable via Builder)
   |
   v
[1.Validate] -> [2.Dedup] -> [3.RateLimit] -> [4.DND/Pref] -> [5.Render]
   |   (Any stage can short-circuit with SUPPRESSED or FAILED result)
   v
[Priority Bulkhead Executor] (CRITICAL | STANDARD | BULK)
   |
   v
[FallbackProviderChain]  (implements ChannelProvider)
   |-- Primary:   Retrying( CircuitBreaker( SendGridEmailProvider ) )
   |-- Secondary: Retrying( CircuitBreaker( SesEmailProvider ) )
   +-> Emits DeliveryEvents -> Listeners (Metrics / Audit / DLQ)
```

### Interceptor Ordering Rationale
Order in the `PreSendInterceptor` chain is a deliberate performance and correctness decision:
1. **`ValidationInterceptor`** runs first (pure CPU, microseconds) to reject malformed addresses or missing required fields before touching caches.
2. **`DeduplicationInterceptor`** runs second to catch duplicate retries *before* consuming a user's rate-limit quota or rendering templates.
3. **`RateLimitInterceptor`** enforces per-recipient / per-tenant caps (e.g., max 5 OTPs per 10 min) before doing preference lookups.
4. **`DndPreferenceInterceptor`** checks quiet hours and opt-outs (always bypassed when `priority == CRITICAL` for fraud/2FA alerts!).
5. **`TemplateRenderInterceptor`** runs last because string interpolation / locale lookup is the heaviest step—no point rendering a message that will be deduplicated or suppressed by DND.

---

## 5. Deep Dives: Concurrency, Fault Tolerance & Resiliency

### Deep Dive 1: Provider Fallback Chain & Lock-Free Circuit Breaker

#### The Bottleneck & Failure Scenario
Suppose Twilio experiences a 15-minute regional outage where every HTTP request hangs for 5 seconds before returning `503`. If 200 concurrent threads keep hitting Twilio, all 200 threads pile up, latencies spike by 5+ seconds per message, and even with fallback enabled, every user pays the full Twilio timeout penalty before reaching Vonage. Worse, if the Circuit Breaker uses a coarse `synchronized` lock around every call—or lets all 200 threads rush into `HALF_OPEN` simultaneously when the cooldown expires—you either create lock contention or trigger a **thundering herd** that knocks Twilio back down the instant it recovers.

#### Trade-Off Matrix (Circuit Breaker Implementation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Coarse `synchronized` Methods + Simple Failure Counter** | Easy to read; strictly linearizable. | Global lock contention under high concurrency; consecutive failure counter resets on 1 lucky success despite 95% error rate. | Low-QPS internal scripts. |
| **B. Time-Windowed Sliding Ring Buffer + `AtomicReference` CAS State Machine** | **Lock-free hot path**; accurate failure-rate % over rolling window; CAS strictly bounds `HALF_OPEN` probe concurrency to `K` calls. | Slightly subtler bucket-rollover math; requires monotonic clock (`System.nanoTime()`). | **Chosen Approach** (High-throughput LLD). |
| **C. External Redis-Backed Distributed Circuit Breaker** | Shares open state across all fleet pods. | Adds network hop & Redis failure mode to every notification; over-engineered for in-process LLD. | Multi-pod global vendor kill-switch. |

#### Concrete Mechanics
1. **State Machine (`CLOSED -> OPEN -> HALF_OPEN`):**

```text
                      failureRate >= threshold
                      (in sliding window, minCalls met)
               +--------------------------------------------+
               |                                            v
          +----+----+                                  +----+----+
    +---->| CLOSED  |                                  |  OPEN   |
    |     +---------+                                  +----+----+
    |     Normal flow.                                 Fail-fast O(1).
    |     Count transient                              No vendor I/O.
    |     fails in atomic                              Fallback chain
    |     ring buckets.                                skips to next.
    |                                                       |
    |   probeSuccesses == K                    elapsed >= openDurationNs
    |   (reset counters)                       (monotonic nanoTime CAS)
    |                                                       v
    |                  +-------------+                 +----+------+
    +------------------|  HALF_OPEN  |<----------------+           |
                       +------+------+                             |
                              |   any probe fails (CAS -> OPEN)    |
                              +------------------------------------+
                              Only K probe permits allowed via CAS;
                              concurrent excess calls fail-fast!
```

2. **Lock-Free Sliding Window (Ring Buffer):** Divide a 10-second window into `N = 10` one-second buckets (`AtomicReferenceArray<Bucket>`). Each bucket holds `(epochSec, LongAdder successes, LongAdder transientFailures)`. On completion, index into `buckets[epochSec % N]`; if the bucket's `epochSec` is stale, CAS a fresh `Bucket(epochSec)` in place. Computing the failure rate sums only non-stale buckets—zero locks on the hot path!
3. **Exact `HALF_OPEN` Probe Admission (No Thundering Herd):** Store state in a single immutable snapshot inside `AtomicReference<BreakerSnapshot>`: `(State state, long openedAtNanos, int halfOpenPermitsInFlight, int halfOpenSuccesses)`. When `state == OPEN` and `nowNanos - openedAtNanos >= openDurationNanos`, a thread attempts a CAS to `HALF_OPEN` with `halfOpenPermitsInFlight = 1`. Up to `K` (e.g., 3) concurrent threads can CAS-increment `halfOpenPermitsInFlight`; the 4th thread immediately gets `CircuitOpenException` (fail-fast to fallback!). If all `K` probes succeed, CAS back to `CLOSED` and reset the window; if any single probe fails transiently, CAS immediately back to `OPEN` with a fresh `openedAtNanos`.
4. **Provider Fallback Chain:** `FallbackProviderChain` iterates through its ordered list `[Primary, Secondary, Tertiary]`. When Primary's `CircuitBreakerProvider` is `OPEN`, it completes immediately with a `CIRCUIT_OPEN` failure in nanoseconds—so the chain skips straight to Secondary with **zero wasted latency**.

---

### Deep Dive 2: Retry Policy, Exponential Backoff + Full Jitter & Error Taxonomy

#### The Bottleneck & Failure Scenario
Two classic bugs ruin notification retry layers:
1. **Retrying Unretryable Errors:** If a caller submits an unsubscribed phone number (`400 InvalidPhoneNumber`) or an expired FCM device token (`UNREGISTERED`), retrying 3 times wastes vendor quota, adds 10 seconds of latency, and—worst of all—falsely trips the Circuit Breaker for healthy traffic!
2. **Synchronized Retry Waves & Blocked Threads:** If 1,000 requests fail during a 1-second AWS SES blip and all 1,000 sleep for exact intervals (`100ms`, `200ms`, `400ms`), they hammer SES in synchronized spikes (**thundering herd**) while pinning 1,000 JVM worker threads inside `Thread.sleep()`.

#### Trade-Off Matrix (Retry Execution Strategy)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Synchronous `while` Loop + `Thread.sleep()`** | 10 lines of code; intuitive stack traces. | Pins OS threads during backoff; causes pool exhaustion and cascading deadlocks. | Never in production async frameworks. |
| **B. Fixed Delay Async Scheduler** | Frees worker threads during wait. | Synchronized retry bursts hammer recovering vendors (`t+1s`, `t+2s`). | Simple single-client cron jobs. |
| **C. Non-Blocking `ScheduledExecutor` + Exponential Backoff with Full Jitter + Deadline Cap** | Zero blocked threads; decorrelates traffic spikes; respects `429 Retry-After` and caller SLA deadline. | Requires `CompletableFuture` chaining (`thenCompose`) and careful exception unwrapping. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Canonical Error Classification (`ErrorCategory`):**
   - **`TRANSIENT`** (`HTTP 500/502/503/504`, `SocketTimeoutException`, `ConnectException`): **Retryable**; counts as a failure in the Circuit Breaker; triggers fallback once retries exhaust.
   - **`RATE_LIMITED`** (`HTTP 429`): **Retryable**; honors vendor `Retry-After` header if within remaining caller deadline, otherwise triggers immediate fallback to Secondary provider (if Secondary has spare quota!).
   - **`PERMANENT`** (`HTTP 400/401/403/404`, `InvalidAddress`, `UnregisteredToken`, `OptedOut`): **Fail-fast immediately**. Do **not** retry, do **not** increment Circuit Breaker failure count, and do **not** fall back to Secondary for payload/recipient bugs (exception: `401 Unauthorized` / bad API key on Primary *should* fall back to Secondary and alert ops!).
2. **Full Jitter Formula (AWS Architecture Best Practice):**
   ```text
   expDelay = min(maxDelayMs, baseDelayMs * 2^attempt)
   sleepMs  = random.nextLong(0, expDelay + 1)  // Full Jitter: [0, expDelay]
   ```
   Full Jitter spreads retry load evenly across `[0, expDelay]`, cutting vendor peak load by >50% compared to unjittered exponential backoff.
3. **End-to-End Deadline Budget & Retry Budget:** Before scheduling any retry, check `nowNanos + millisToNanos(sleepMs) < request.deadlineNanos()`. If the backoff alone would breach the caller's SLA (e.g., 3s budget for a login OTP), abort retries immediately and fail over to the Secondary provider while time remains! Pair this with a per-provider **Retry Budget** (e.g., retries cannot exceed 20% of total traffic) to prevent retry amplification during partial brownouts.

---

### Deep Dive 3: Non-Blocking Async Dispatch & Priority Bulkhead Executors

#### The Bottleneck & Failure Scenario
Imagine a single `Executors.newFixedThreadPool(32)` backing the entire notification framework. At 9:00 AM, Walmart triggers a 200,000-user flash-sale promo (`BULK`). Its queue (`LinkedBlockingQueue`, unbounded by default!) fills with 200,000 tasks. At 9:00:01 AM, a JPMorgan Chase customer requests a 2FA OTP (`CRITICAL`). That OTP lands at position #200,001—arriving 4 minutes late, after the login session expired—while the JVM bleeds heap memory toward `OutOfMemoryError`.

#### Trade-Off Matrix (Concurrency & Isolation Model)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Shared Unbounded Thread Pool** | Minimal boilerplate. | Severe Head-of-Line (HoL) blocking; `BULK` starves `CRITICAL`; OOM risk under bursts. | Toy demos only. |
| **B. Single `PriorityBlockingQueue` Pool** | `CRITICAL` jumps ahead of `BULK` in queue. | Still shares worker threads—if all 32 threads are stuck on slow `BULK` I/O, `CRITICAL` still waits; unbounded queue risks OOM. | CPU-bound homogeneous tasks. |
| **C. Dedicated Priority Bulkhead Pools (Bounded Queues + Non-Blocking Retry Timer)** | Strict thread + queue isolation per priority tier; zero HoL starvation; predictable memory bounds; explicit backpressure. | Requires tuning pool sizes per tier and graceful shutdown orchestration. | **Chosen Approach** (Production multi-tier frameworks). |

#### Concrete Mechanics

```text
Caller Thread (HTTP/gRPC) -- returns CompletableFuture immediately (< 1ms)
   |
   +--> CRITICAL (OTP/2FA)    --> [Pool: 16 threads | Q: 256  | Abort]
   +--> STANDARD (Orders)     --> [Pool: 32 threads | Q: 1024 | Abort]
   +--> BULK (Marketing)      --> [Pool: 8  threads | Q: 512  | Reject/DLQ]
                                         |
                                         v (async vendor I/O)
                               [ChannelProvider Call]
                                  |               |
                           (Transient 503/429) (Success / Permanent 400)
                                  |               |
                                  v               v
                     [Retry Timer Wheel]     [Complete Future]
                     (ScheduledExecutor)     [Notify Listeners]
                     Zero thread.sleep()!
```

- **Bounded Queues + Safe Rejection Policy:** Use `ArrayBlockingQueue` (bounded) with `AbortPolicy` (catching `RejectedExecutionException` to return a failed `CompletableFuture` with `BACKPRESSURE_REJECTED` or route `BULK` tasks to a DLQ). **Never** use `CallerRunsPolicy` on an HTTP server thread—it silently hijacks the caller's Tomcat/Netty event-loop thread!
- **Separate Non-Blocking Retry Timer:** A lightweight 2-thread `ScheduledExecutorService` acts strictly as a timer wheel: when a delay fires, it dispatches the retry callback onto the request's **Bulkhead Executor**, never executing network I/O on the timer thread.
- **Channel-Level Semaphore Bulkheads (Optional Second Layer):** Inside each `ChannelProvider` (e.g., Twilio), cap max in-flight async HTTP calls via a `Semaphore(maxInFlight)` so one slow provider cannot saturate the shared HTTP connection pool for other channels.

---

## 6. Edge Cases & Open/Closed Principle Proof

### Proof of Open/Closed Principle: Adding WhatsApp or Slack with Zero Core Edits
Suppose Product asks to add **WhatsApp** (via Meta Cloud API with Twilio WhatsApp as fallback) and **Slack** (for internal Ops alerts). Because the core `NotificationDispatcher` depends solely on `ChannelType`, `ChannelProvider`, and `ChannelProviderRegistry`, **zero lines of core orchestrator code change**:

1. **Define Channel Constant (in caller/plugin module):** `ChannelType WHATSAPP = ChannelType.of("WHATSAPP");`
2. **Implement Strategy Leaves:** Write `MetaWhatsAppProvider implements ChannelProvider` and `TwilioWhatsAppProvider implements ChannelProvider` (mapping Meta/Twilio error codes to `ErrorCategory`).
3. **Compose & Register at Startup (DI / Spring / ServiceLoader):**
   ```java
   ChannelProvider meta = new RetryingProvider(
       new CircuitBreakerProvider(new MetaWhatsAppProvider(http), cbCfg), retryCfg, timer);
   ChannelProvider twilioWa = new RetryingProvider(
       new CircuitBreakerProvider(new TwilioWhatsAppProvider(http), cbCfg), retryCfg, timer);
   registry.register(WHATSAPP, new FallbackProviderChain(WHATSAPP, List.of(meta, twilioWa), bus));
   ```
4. **Done!** WhatsApp immediately inherits Validation, Deduplication, Rate Limiting, DND, Templating, Priority Bulkheads, Lock-Free Circuit Breaking, Full-Jitter Retries, Fallback, and Audit Callbacks without touching `NotificationDispatcher`.

### Critical Subtle Edge Cases
1. **The Decorator Nesting Order Trap:** Always wrap **`RetryingProvider( CircuitBreakerProvider( RawProvider ) )`**, **NOT** `CircuitBreakerProvider( RetryingProvider( RawProvider ) )`!
   - *Why?* When `Retrying` is outside `CircuitBreaker`, every failed attempt updates the breaker's sliding window—so if the breaker trips on attempt #2, attempt #3 short-circuits instantaneously instead of hammering a dead vendor. In the reverse order, the breaker stays blind until all retries finish and counts 4 failures as only 1!
2. **Concurrent Duplicate Dispatch Race (`TOCTOU`):** If two threads call `sendAsync()` at the same microsecond with the same `idempotencyKey`, a naive `if (!cache.containsKey(k)) { cache.put(k, ...); }` dispatches **twice**. Solve atomically with `ConcurrentHashMap.putIfAbsent(key, entry)` (or `computeIfAbsent` returning the in-flight `CompletableFuture` to coalesce duplicates safely).
3. **Observer Exception Isolation:** If a custom `AuditLogListener` throws a `RuntimeException` or blocks on disk I/O, it must **never** flip a `SENT` `NotificationResult` into a failure or stall the dispatch thread. Wrap listener invocation in `try/catch` and execute slow observers asynchronously on a dedicated event pool.
4. **Monotonic Time vs. Wall-Clock Skew:** NTP adjustments can jump `System.currentTimeMillis()` backward, freezing an `OPEN` circuit breaker indefinitely. Always use `System.nanoTime()` for elapsed cooldowns, sliding-window buckets, and request deadlines; use wall-clock `Instant` only for DND local-time checks and audit logs.
5. **Retry + Fallback Interaction on Vendor Auth Failure (`401`):** A `400 InvalidPhoneNumber` is a *recipient* permanent error (don't retry, don't fall back). A `401 InvalidApiKey` is a *provider-config* permanent error (don't retry Primary, **do** fall back to Secondary and fire a P1 ops alert). Distinguish `PERMANENT_RECIPIENT` vs. `PERMANENT_PROVIDER` in `ErrorCategory`!

---

## 7. Clean, Thread-Safe Java Code Skeleton

The skeleton below demonstrates the core immutable models, SOLID interfaces, lock-free atomic Circuit Breaker decorator, non-blocking Full-Jitter Retry decorator, Fallback Chain, and Priority Bulkhead Dispatcher (Java 17+).

```java
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

// 1. IMMUTABLE DOMAIN MODELS (ChannelType is a Value Object, not a closed enum!)
public record ChannelType(String name) {
    public static final ChannelType EMAIL = new ChannelType("EMAIL");
    public static final ChannelType SMS   = new ChannelType("SMS");
    public static final ChannelType PUSH  = new ChannelType("PUSH");
    public ChannelType {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("blank");
        name = name.trim().toUpperCase(Locale.ROOT);
    }
    public static ChannelType of(String name) { return new ChannelType(name); }
}

public enum Priority { CRITICAL, STANDARD, BULK }

public enum ErrorCategory {
    TRANSIENT,           // 503/504/timeout: retry + count in breaker + fallback
    RATE_LIMITED,        // 429: retry honoring Retry-After or fallback
    PERMANENT_PROVIDER,  // 401/403 bad vendor key: no retry, DO fallback + alert
    PERMANENT_RECIPIENT, // 400 invalid addr/token: fail-fast, NO retry/fallback
    CIRCUIT_OPEN         // Breaker OPEN: O(1) skip to fallback
}

public record DeliveryError(ErrorCategory cat, String code, String msg, long retryAfterMs) {
    public boolean isRetryable() {
        return cat == ErrorCategory.TRANSIENT || cat == ErrorCategory.RATE_LIMITED;
    }
    public boolean allowsFallback() { return cat != ErrorCategory.PERMANENT_RECIPIENT; }
    public boolean tripsBreaker() {
        return cat == ErrorCategory.TRANSIENT || cat == ErrorCategory.PERMANENT_PROVIDER;
    }
}

public final class NotificationRequest {
    public final String requestId, idempotencyKey, recipientId, destination, templateId, body;
    public final ChannelType channel;
    public final Priority priority;
    public final Map<String, String> params;
    public final long deadlineNanos;

    private NotificationRequest(Builder b) {
        this.requestId = Objects.requireNonNull(b.requestId);
        this.idempotencyKey = Objects.requireNonNull(b.idempotencyKey);
        this.recipientId = Objects.requireNonNull(b.recipientId);
        this.destination = Objects.requireNonNull(b.destination);
        this.channel = Objects.requireNonNull(b.channel);
        this.priority = b.priority; this.templateId = b.templateId;
        this.params = Map.copyOf(b.params); this.body = b.body;
        this.deadlineNanos = b.deadlineNanos;
    }
    public NotificationRequest withRenderedBody(String rendered) {
        return Builder.from(this).body(rendered).build();
    }
    public static final class Builder {
        private String requestId = UUID.randomUUID().toString();
        private String idempotencyKey, recipientId, destination, templateId, body;
        private ChannelType channel;
        private Priority priority = Priority.STANDARD;
        private Map<String, String> params = new HashMap<>();
        private long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);

        public Builder idempotencyKey(String v) { this.idempotencyKey = v; return this; }
        public Builder recipient(String id, String d) { this.recipientId = id; this.destination = d; return this; }
        public Builder channel(ChannelType c) { this.channel = c; return this; }
        public Builder priority(Priority p) { this.priority = p; return this; }
        public Builder template(String id, Map<String, String> p) { this.templateId = id; this.params = new HashMap<>(p); return this; }
        public Builder body(String b) { this.body = b; return this; }
        public Builder timeoutMs(long ms) { this.deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms); return this; }
        public NotificationRequest build() { return new NotificationRequest(this); }
        static Builder from(NotificationRequest r) {
            Builder b = new Builder().idempotencyKey(r.idempotencyKey)
                .recipient(r.recipientId, r.destination).channel(r.channel)
                .priority(r.priority).template(r.templateId, r.params).body(r.body);
            b.requestId = r.requestId; b.deadlineNanos = r.deadlineNanos; return b;
        }
    }
}

public record NotificationResult(String reqId, String status, String providerId, String extId, DeliveryError err) {
    public boolean isSuccess() { return "SENT".equals(status); }
    public static NotificationResult sent(String id, String pid, String ext) {
        return new NotificationResult(id, "SENT", pid, ext, null);
    }
    public static NotificationResult failed(String id, String pid, DeliveryError e) {
        return new NotificationResult(id, "FAILED", pid, null, e);
    }
}

// 2. CORE EXTENSIBLE INTERFACES (Strategy, Chain of Responsibility, Observer)
public interface ChannelProvider {
    String providerId();
    ChannelType channel();
    CompletableFuture<NotificationResult> sendAsync(NotificationRequest req);
}
public interface PreSendInterceptor {
    CompletableFuture<NotificationResult> intercept(NotificationRequest req, InterceptorChain next);
}
@FunctionalInterface public interface InterceptorChain {
    CompletableFuture<NotificationResult> proceed(NotificationRequest req);
}
public record DeliveryEvent(String type, String reqId, String providerId, String detail, long tsMs) {}
@FunctionalInterface public interface DeliveryEventListener { void onEvent(DeliveryEvent e); }

// 3. LOCK-FREE CIRCUIT BREAKER DECORATOR (Atomic Snapshot + Ring-Buffer Window)
public final class CircuitBreakerProvider implements ChannelProvider {
    enum State { CLOSED, OPEN, HALF_OPEN }
    record Snapshot(State state, long openedAtNs, int probesIssued, int probeWins) {}
    static final class Bucket {
        final long sec; final LongAdder ok = new LongAdder(), fail = new LongAdder();
        Bucket(long sec) { this.sec = sec; }
    }

    private final ChannelProvider delegate;
    private final int windowSecs, minCalls, maxProbes;
    private final double failThreshold;
    private final long openDurationNs;
    private final AtomicReference<Snapshot> stateRef = new AtomicReference<>(new Snapshot(State.CLOSED, 0, 0, 0));
    private final AtomicReferenceArray<Bucket> ring;

    public CircuitBreakerProvider(ChannelProvider delegate, int windowSecs, int minCalls,
                                  double failThreshold, long openDurationMs, int maxProbes) {
        this.delegate = delegate; this.windowSecs = windowSecs; this.minCalls = minCalls;
        this.failThreshold = failThreshold; this.maxProbes = maxProbes;
        this.openDurationNs = TimeUnit.MILLISECONDS.toNanos(openDurationMs);
        this.ring = new AtomicReferenceArray<>(windowSecs);
    }
    @Override public String providerId() { return delegate.providerId(); }
    @Override public ChannelType channel() { return delegate.channel(); }

    @Override
    public CompletableFuture<NotificationResult> sendAsync(NotificationRequest req) {
        if (!tryAcquire(System.nanoTime())) {
            return CompletableFuture.completedFuture(NotificationResult.failed(
                req.requestId, providerId(),
                new DeliveryError(ErrorCategory.CIRCUIT_OPEN, "CB_OPEN", "Circuit open", 0)));
        }
        return delegate.sendAsync(req).whenComplete((res, ex) -> {
            boolean fail = (ex != null) || (!res.isSuccess() && res.err() != null && res.err().tripsBreaker());
            recordOutcome(!fail, System.nanoTime());
        });
    }

    private boolean tryAcquire(long nowNs) {
        while (true) {
            Snapshot cur = stateRef.get();
            if (cur.state == State.CLOSED) return true;
            if (cur.state == State.OPEN) {
                if (nowNs - cur.openedAtNs < openDurationNs) return false;
                if (stateRef.compareAndSet(cur, new Snapshot(State.HALF_OPEN, cur.openedAtNs, 1, 0))) return true;
            } else { // HALF_OPEN: strictly cap total trial probes via CAS
                if (cur.probesIssued >= maxProbes) return false;
                Snapshot next = new Snapshot(State.HALF_OPEN, cur.openedAtNs, cur.probesIssued + 1, cur.probeWins);
                if (stateRef.compareAndSet(cur, next)) return true;
            }
        }
    }

    private void recordOutcome(boolean ok, long nowNs) {
        Snapshot cur = stateRef.get();
        if (cur.state == State.HALF_OPEN) {
            if (!ok) { stateRef.compareAndSet(cur, new Snapshot(State.OPEN, nowNs, 0, 0)); return; }
            while (true) {
                Snapshot s = stateRef.get();
                if (s.state != State.HALF_OPEN) return;
                int wins = s.probeWins + 1;
                Snapshot next = (wins >= maxProbes)
                    ? new Snapshot(State.CLOSED, 0, 0, 0)
                    : new Snapshot(State.HALF_OPEN, s.openedAtNs, s.probesIssued, wins);
                if (stateRef.compareAndSet(s, next)) {
                    if (next.state == State.CLOSED) for (int i = 0; i < windowSecs; i++) ring.set(i, null);
                    return;
                }
            }
        }
        long sec = TimeUnit.NANOSECONDS.toSeconds(nowNs);
        Bucket b = currentBucket(sec);
        if (ok) b.ok.increment(); else b.fail.increment();
        if (!ok && shouldTrip(sec)) stateRef.compareAndSet(cur, new Snapshot(State.OPEN, nowNs, 0, 0));
    }

    private Bucket currentBucket(long sec) {
        int idx = (int) Math.floorMod(sec, windowSecs);
        while (true) {
            Bucket cur = ring.get(idx);
            if (cur != null && cur.sec == sec) return cur;
            Bucket fresh = new Bucket(sec);
            if (ring.compareAndSet(idx, cur, fresh)) return fresh;
        }
    }

    private boolean shouldTrip(long nowSec) {
        long ok = 0, fail = 0;
        for (int i = 0; i < windowSecs; i++) {
            Bucket b = ring.get(i);
            if (b != null && (nowSec - b.sec) < windowSecs) { ok += b.ok.sum(); fail += b.fail.sum(); }
        }
        long total = ok + fail;
        return total >= minCalls && ((double) fail / total) >= failThreshold;
    }
}

// 4. NON-BLOCKING RETRYING DECORATOR (Full Jitter + Deadline Cap)
public final class RetryingProvider implements ChannelProvider {
    private final ChannelProvider delegate;
    private final int maxAttempts;
    private final long baseDelayMs, maxDelayMs;
    private final ScheduledExecutorService timer;
    private final Executor dispatchPool;

    public RetryingProvider(ChannelProvider d, int maxAttempts, long baseMs, long maxMs,
                            ScheduledExecutorService timer, Executor dispatchPool) {
        this.delegate = d; this.maxAttempts = maxAttempts; this.baseDelayMs = baseMs;
        this.maxDelayMs = maxMs; this.timer = timer; this.dispatchPool = dispatchPool;
    }
    @Override public String providerId() { return delegate.providerId(); }
    @Override public ChannelType channel() { return delegate.channel(); }
    @Override public CompletableFuture<NotificationResult> sendAsync(NotificationRequest req) { return attempt(req, 1); }

    private CompletableFuture<NotificationResult> attempt(NotificationRequest req, int n) {
        return delegate.sendAsync(req).thenCompose(res -> {
            if (res.isSuccess() || n >= maxAttempts || res.err() == null || !res.err().isRetryable())
                return CompletableFuture.completedFuture(res);
            long exp = Math.min(maxDelayMs, baseDelayMs * (1L << Math.min(n - 1, 10)));
            long delayMs = res.err().retryAfterMs() > 0
                ? Math.min(maxDelayMs, res.err().retryAfterMs())
                : ThreadLocalRandom.current().nextLong(0, exp + 1); // Full Jitter
            if (System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delayMs) >= req.deadlineNanos)
                return CompletableFuture.completedFuture(res); // Preserve budget for fallback
            CompletableFuture<NotificationResult> next = new CompletableFuture<>();
            timer.schedule(() -> {
                try {
                    dispatchPool.execute(() -> attempt(req, n + 1).whenComplete((r, ex) -> {
                        if (ex != null) next.completeExceptionally(ex); else next.complete(r);
                    }));
                } catch (RejectedExecutionException rex) { next.complete(res); }
            }, delayMs, TimeUnit.MILLISECONDS);
            return next;
        });
    }
}

// 5. FALLBACK CHAIN & PRIORITY BULKHEAD DISPATCHER
public final class FallbackProviderChain implements ChannelProvider {
    private final ChannelType channel;
    private final List<ChannelProvider> providers;
    private final List<DeliveryEventListener> listeners;

    public FallbackProviderChain(ChannelType c, List<ChannelProvider> ps, List<DeliveryEventListener> ls) {
        if (ps.isEmpty()) throw new IllegalArgumentException("providers required");
        this.channel = c; this.providers = List.copyOf(ps); this.listeners = ls;
    }
    @Override public String providerId() { return "FALLBACK_" + channel.name(); }
    @Override public ChannelType channel() { return channel; }
    @Override public CompletableFuture<NotificationResult> sendAsync(NotificationRequest req) { return tryIdx(req, 0); }

    private CompletableFuture<NotificationResult> tryIdx(NotificationRequest req, int i) {
        ChannelProvider p = providers.get(i);
        return p.sendAsync(req).thenCompose(res -> {
            if (res.isSuccess() || i + 1 >= providers.size()
                || (res.err() != null && !res.err().allowsFallback())
                || System.nanoTime() >= req.deadlineNanos) {
                return CompletableFuture.completedFuture(res);
            }
            DeliveryEvent e = new DeliveryEvent("FALLBACK", req.requestId, p.providerId(),
                "Next->" + providers.get(i + 1).providerId(), System.currentTimeMillis());
            listeners.forEach(l -> { try { l.onEvent(e); } catch (RuntimeException ignored) {} });
            return tryIdx(req, i + 1);
        });
    }
}

public final class NotificationDispatcher {
    private final List<PreSendInterceptor> interceptors;
    private final ConcurrentHashMap<ChannelType, ChannelProvider> registry = new ConcurrentHashMap<>();
    private final EnumMap<Priority, ExecutorService> bulkheads;
    private final CopyOnWriteArrayList<DeliveryEventListener> listeners = new CopyOnWriteArrayList<>();

    public NotificationDispatcher(List<PreSendInterceptor> interceptors, EnumMap<Priority, ExecutorService> bulkheads) {
        this.interceptors = List.copyOf(interceptors); this.bulkheads = bulkheads;
    }
    public void registerChannel(ChannelType type, ChannelProvider provider) { registry.put(type, provider); }
    public void addListener(DeliveryEventListener l) { listeners.add(l); }

    public CompletableFuture<NotificationResult> sendAsync(NotificationRequest req) {
        try {
            return CompletableFuture.supplyAsync(() -> runPipeline(req, 0), bulkheads.get(req.priority))
                .thenCompose(cf -> cf)
                .whenComplete((res, ex) -> emitFinal(req, res, ex));
        } catch (RejectedExecutionException rex) {
            return CompletableFuture.completedFuture(NotificationResult.failed(
                req.requestId, "BULKHEAD",
                new DeliveryError(ErrorCategory.RATE_LIMITED, "POOL_FULL", rex.getMessage(), 0)));
        }
    }

    private CompletableFuture<NotificationResult> runPipeline(NotificationRequest req, int idx) {
        if (idx < interceptors.size())
            return interceptors.get(idx).intercept(req, next -> runPipeline(next, idx + 1));
        ChannelProvider provider = registry.get(req.channel);
        if (provider == null)
            return CompletableFuture.completedFuture(NotificationResult.failed(req.requestId, "REGISTRY",
                new DeliveryError(ErrorCategory.PERMANENT_RECIPIENT, "NO_CHANNEL", req.channel.name(), 0)));
        return provider.sendAsync(req);
    }

    private void emitFinal(NotificationRequest req, NotificationResult res, Throwable ex) {
        String type = (ex == null && res != null && res.isSuccess()) ? "SUCCEEDED" : "FAILED";
        DeliveryEvent evt = new DeliveryEvent(type, req.requestId,
            res != null ? res.providerId() : "DISPATCHER",
            ex != null ? ex.getMessage() : (res != null ? res.status() : "ERR"), System.currentTimeMillis());
        listeners.forEach(l -> { try { l.onEvent(evt); } catch (RuntimeException ignored) {} });
    }
}
```

---

## 8. Interviewer Curveballs & Follow-Up Drills

**Q1: Why wrap `RetryingProvider` around `CircuitBreakerProvider` instead of the reverse?**
> Because each retry attempt must consult and report to the Circuit Breaker individually. If `Retrying` is outside `CircuitBreaker`, a tripping breaker immediately short-circuits remaining retry attempts on Primary and fails over to Secondary in microseconds. Reversing them hides failing retries until all attempts finish and counts a 4-attempt storm as only 1 failure!

**Q2: What if a vendor returns a `504 Gateway Timeout` after actually sending the SMS? Won't retrying or falling back send a duplicate SMS?**
> Yes—this is the classic at-least-once delivery hazard on ambiguous timeouts. Mitigate it in two ways: (1) pass `request.idempotencyKey` to the vendor's `Idempotency-Key` header (supported by Twilio/SendGrid/AWS) so retries on the *same* provider deduplicate safely; (2) for `CRITICAL` idempotent-sensitive alerts vs. `OTP`, expose a per-request `FallbackPolicy` (`FAILOVER_ON_AMBIGUOUS_TIMEOUT` true for OTP—better 2 SMS than locked out—vs. false for sensitive legal notices).

**Q3: How do you implement dynamic weighted routing (e.g., 80% SendGrid / 20% AWS SES for cost optimization or canary testing) without changing `NotificationDispatcher`?**
> Add a **`WeightedRoutingProvider implements ChannelProvider`** (another Strategy/Composite!) that wraps the same decorated providers and picks the primary via weighted random or consistent hashing before falling back to the remaining healthy providers. Because it implements `ChannelProvider`, it plugs straight into `ChannelProviderRegistry` with zero orchestrator edits.

**Q4: In `DeduplicationInterceptor`, how do you prevent memory leaks and handle a crash or failure after reserving the `idempotencyKey`?**
> Use a bounded TTL cache (e.g., Caffeine with `maximumSize` + `expireAfterWrite(10 min)` for local dedup, or a `DedupStore` interface backed by Redis `SET NX EX` for multi-node). Store an atomic state (`IN_FLIGHT` -> `SENT`); if the final `NotificationResult` is `FAILED` (transient/exhausted), evict the key in `whenComplete` so the caller can legitimately retry later!

**Q5: How do you perform a zero-drop graceful shutdown when the JVM receives `SIGTERM` (e.g., Kubernetes pod rollout)?**
> Stop accepting new requests at the dispatcher gate (`AtomicBoolean accepting = false`), call `shutdown()` on each Bulkhead `ExecutorService` and the retry `ScheduledExecutorService`, and `awaitTermination(graceSeconds)` so in-flight HTTP calls and pending callbacks finish cleanly. Any scheduled retries whose delay exceeds the shutdown grace window are flushed immediately to the DLQ listener before exit.

**Q6: How would you write fast, deterministic unit tests for the Circuit Breaker cooldown and Full-Jitter retries without calling `Thread.sleep()`?**
> Inject a `LongSupplier nanoTimeSource` (defaulting to `System::nanoTime`), a `Random` supplier, and a fake/manual `ScheduledExecutorService` that captures scheduled runnables and advances virtual time on demand. Tests can verify `CLOSED -> OPEN -> HALF_OPEN -> CLOSED` and 5-attempt jitter bounds in `< 5ms` with zero flakiness.

---

## 9. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key LLD / Concurrency Choice |
| :--- | :--- |
| **Core Extensibility (OCP)** | `ChannelType` as a value object (not closed `enum`) + `ChannelProviderRegistry` (`ChannelType -> ChannelProvider`). Adding WhatsApp/Slack = **0 core edits**. |
| **Pre-Send Pipeline** | **Chain of Responsibility**: `Validate -> Dedup -> RateLimit -> DND/Pref -> Render` (cheapest checks first; `CRITICAL` bypasses DND). |
| **Decorator Composition** | `FallbackProviderChain( Retrying( CircuitBreaker( RawProvider ) ) )` — `Retrying` **outside** `CircuitBreaker` so trips abort retries instantly. |
| **Circuit Breaker Concurrency** | Lock-free `AtomicReference<Snapshot>` + sliding-window `AtomicReferenceArray<Bucket>` (`LongAdder`); CAS-bounded `HALF_OPEN` probe permits prevent thundering herds; `System.nanoTime()` avoids NTP clock skew. |
| **Error Taxonomy & Retries** | Retry `TRANSIENT` (`503`/timeout) & `RATE_LIMITED` (`429`) with **Full Jitter** on non-blocking `ScheduledExecutorService` bounded by `deadlineNanos`. Fail-fast `PERMANENT_RECIPIENT` (`400`/bad token); fail-over `PERMANENT_PROVIDER` (`401`). |
| **Priority Isolation** | Dedicated **Priority Bulkhead Executors** (`CRITICAL`, `STANDARD`, `BULK`) with bounded `ArrayBlockingQueue` + `AbortPolicy` (never `CallerRunsPolicy` or unbounded queues). |
| **Callbacks & Safety** | `CopyOnWriteArrayList<DeliveryEventListener>` with per-listener `try/catch` isolation; atomic `putIfAbsent` dedup; graceful drain + DLQ flush on `SIGTERM`. |
