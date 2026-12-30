← [08. Numerical Pricing: Monte Carlo, PDEs & AAD](08-numerical-pricing-monte-carlo-and-pde-methods.md) · [Index](../README.md) · Next: [10. Quant Python, SQL & KDB+/q Data Stack →](10-quant-python-sql-and-kdb-q-stack.md)

# 09. Quant C++20/26, Templates & Live Drills

Quant and High-Frequency Trading (HFT) interviews do not test whether you know C++ syntax — they test whether you know what the compiler, allocator, and cache hierarchy actually execute when your code runs on a hot path.

**Reading time:** ~15 min

---

## 1. The Mental Model: Ownership, Layout & Dispatch

Managed runtimes hide three questions that dominate trading latency: **who owns each byte**, **where those bytes sit in memory**, and **when polymorphism resolves**. A Garbage Collector (GC) pause of 2 ms is invisible in a web API; on a NASDAQ, CME, or NSE quoting engine at Citadel Securities, Hudson River Trading (HRT), Optiver, Jump Trading, or Tower Research, a 2 ms stall means getting picked off on stale quotes across every symbol.

C++ deletes the GC and hands those three decisions back to the engineer. Every modern C++ feature from C++11 through C++26 exists to make **deterministic lifetime**, **contiguous cache layout**, and **zero-overhead compile-time dispatch** expressible without raw pointer bugs.

```text
  THE QUANT C++ INTERVIEW LADDER (BANK vs HFT BAR)
  ┌────────────────────────────────────────────────────┐
  │ BANK / HEDGE FUND DESK BAR (GS, MS, Two Sigma)     │
  │  RAII · Rule of 0/5 · Move/noexcept · Smart Ptrs   │
  │  C++20 Concepts · STL Complexity · ASan / UBSan    │
  └─────────────────────────┬──────────────────────────┘
                            │ + nanosecond hot path
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ HFT / MARKET-MAKER BAR (Optiver, HRT, Citadel Sec) │
  │  CRTP / Deducing this · Flat Maps & Slab Pools     │
  │  Zero-Alloc Hot Path · Lock-Free SPSC · perf c2c   │
  └────────────────────────────────────────────────────┘
```

For deep CPU pipeline, branchless `CMOV`, Structure-of-Arrays (SoA), and `rdtscp` microarchitecture mechanics, see [HFT & Low-Latency Ch 05](../../hft-low-latency/05-mechanical-sympathy-and-branchless-cpp.md). For deep C++26 memory-order formalisms, Read-Copy-Update (RCU), epoch reclamation, and hazard pointers, see [Concurrency & Parallelism Ch 04](../../concurrency-and-parallelism/01-foundations-and-memory-models/04-cpp-go-and-rust-memory-models.md). This chapter focuses on the **Modern C++20/23/26 language mechanics, templates, STL container traps, custom allocators, build tooling, and live-coding drills** tested across quant loops.

---

## 2. Modern C++ Core: Lifetime, Values & Hot-Path Errors

### Value Categories, Move Semantics & the `noexcept` Trap

Every C++ expression has a type and a **value category** governing whether the compiler may safely steal its internal buffers:

```text
                  expression
                 /          \
           glvalue          rvalue
           (has ID)        (movable)
           /     \          /     \
       lvalue   xvalue  xvalue   prvalue
       (named) (expiring)       (pure temp)
```

- **lvalue:** has persistent identity (`Order o;`, `*ptr`). Cannot be gutted implicitly.
- **prvalue (pure rvalue):** an unnamed temporary (`Order{101, 50}`, `make_quote()`). Since **C++17 Guaranteed Copy Elision**, returning a prvalue constructs the object **directly in the caller's stack slot** — zero copy, zero move. Returning a *named* local relies on optional Named Return Value Optimization (NRVO). Never write `return std::move(local);` — casting to an xvalue disables NRVO and forces a move where you would have paid nothing.
- **xvalue (expiring value):** an object explicitly cast to an rvalue reference via `std::move(x)`. **`std::move` executes zero instructions at runtime** — it is literally `static_cast<std::remove_reference_t<T>&&>(x)`. Overload resolution then picks the move constructor if one exists, leaving the source in a *valid but unspecified* state (destructible and assignable, never assumed empty).

**The #1 move-semantics performance trap:** always mark move constructors and move-assignment operators `noexcept`. When `std::vector` reallocates to grow, it must preserve the **strong exception guarantee** (if an element throws mid-transfer, the original vector stays intact). If `T(T&&)` is not `noexcept`, `std::vector` uses `std::move_if_noexcept` and **silently falls back to `O(n)` copying** instead of `O(1)` moving.

### RAII, Rule of 0/3/5 & Smart Pointers

**Resource Acquisition Is Initialization (RAII)** binds every resource (heap buffer, mutex lock, socket, file descriptor) to an object's scope so its destructor releases it deterministically — even during stack unwinding from an exception.

- **Rule of Zero (default target):** Own no raw resources directly; compose from RAII members (`std::vector`, `std::unique_ptr`, `std::jthread`). Write none of the five special members.
- **Rule of Three / Five:** If you implement a custom wrapper (destructor, copy ctor, copy assign, move ctor, move assign), explicitly define (`=default` or `=delete`) all five.
- **The silent suppression trap:** Declaring *any* user destructor — even `~Quote() = default;` — **suppresses the implicit move constructor and move assignment**. Every move of `Quote` silently degrades to a deep copy across the entire codebase.

| Pointer | Size / Cost | Ownership | Hot-Path Verdict |
|---|---|---|---|
| `unique_ptr<T>` | 8 B (stateless deleter) | Exclusive, move-only | Good off hot loop |
| `shared_ptr<T>` | 16 B + atomic refcount | Shared control block | Avoid (cache bounce) |
| `weak_ptr<T>` | 16 B (non-owning) | Breaks ref cycles | Locks via `.lock()` |
| Pool handle | 4 B (`uint32_t` index) | Pre-allocated slab | **HFT gold standard** |

`std::unique_ptr` uses Empty Base Optimization (EBO) — or C++20 `[[no_unique_address]]` — so a stateless deleter adds zero bytes. `std::shared_ptr` stores two pointers (object + heap control block holding atomic strong/weak counts, deleter, and allocator). Copying a `shared_ptr` across threads triggers an atomic `LOCK XADD` cache-line bounce; note also that the control block is thread-safe, **not the pointee**. `std::make_shared` fuses object + control block into one allocation for better locality, with one subtle trade-off: the object's memory cannot be returned to the OS until the **last `weak_ptr` dies**, even after strong count hits zero.

### Vocabulary Types, Zero-Exception Errors & UB Guards

Modern quant C++ replaces raw pointers, magic sentinels (`-1.0`, `NaN`), and hot-path exceptions with zero-overhead value types:

- **`std::string_view` (C++17) & `std::span<T>` (C++20):** Non-owning `{ptr, size}` views over character buffers and contiguous arrays. Parsing a FIX or ITCH wire packet into `string_view` fields performs zero heap allocations. C++23 **`std::mdspan`** extends `span` to multi-dimensional views — ideal for 2D implied-volatility surfaces and correlation matrices over flat buffers. **Trap:** Neither owns memory; returning a `string_view` into a temporary or storing a `span` past a `vector` reallocation is instant Use-After-Free (UAF) Undefined Behavior (UB), and `string_view` is not null-terminated for C APIs.
- **`std::optional<T>` & `std::variant<Ts...>` (C++17):** `optional` encodes absent rates without `nullptr` or `NaN`; `variant` is a stack-allocated, type-safe tagged union dispatched via `std::visit` without heap allocation or vtables.
- **`std::expected<T, E>` (C++23):** Returns either a valid value `T` or a typed error `E` without exception unwinding. Table-based exceptions cost ~zero when *not* thrown (though they bloat binary cold tables and inhibit some optimizations), but throwing costs microseconds. HFT hot loops often compile with `-fno-exceptions -fno-rtti` and return `std::expected<Price, RejectReason>` on reject/parse paths.

**Five UB families actively audited in trading code:** (1) **Signed integer overflow** (UB — compiler folds `x + 1 > x` to `true`; unsigned arithmetic wraps cleanly); (2) **Strict aliasing** (reinterpreting wire bytes via `reinterpret_cast<Order*>(buf)` is UB — use C++20 `std::bit_cast` or `std::memcpy`, both compile to zero overhead); (3) **Dangling references/views** (including `[&]` lambdas outliving local scope); (4) **Out-of-bounds / uninitialized reads** and **One Definition Rule (ODR)** mismatches across Translation Units (e.g., differing `#pragma pack` or `-D` flags); (5) **Data races** (in C++, an unsynchronized conflicting write is UB, not a "stale read").

---

## 3. Templates & Compile-Time Polymorphism

### Why Virtual Dispatch Hurts Hot Loops

Every polymorphic class carries a hidden 8-byte `vptr` pointing to a static `vtable` of function pointers. A virtual call requires loading `vptr`, indexing the `vtable`, and executing an **indirect branch**.

```text
  VIRTUAL DISPATCH             CRTP / C++23 DEDUCING THIS
  obj ─► [vptr | px | qty]     Payoff<Call>::eval(s)
           │                     │ compile-time bind
           ▼                     ▼
  vtable: [ ~Dtor | eval ]     inline Call::eval_impl(s)
           │ indirect jump       → const-folded + SIMD
           ▼ (~15-20 cyc miss)   → sizeof(Call) = 8 B
```

Three hidden costs matter more than the two pointer loads:
1. **Blocked inlining:** The optimizer cannot see across an indirect call, killing constant folding, dead-code elimination, and SIMD vectorization inside pricing or tick loops.
2. **Branch misprediction:** Heterogenous order streams cause indirect branch misses (~15–20 cycle pipeline flush).
3. **Broken triviality:** Adding a `vptr` makes `std::is_trivially_copyable_v<T>` **false**, forbidding safe `memcpy` into shared-memory ring buffers or wire serialization. Multiple inheritance of state adds extra `vptr`s and `this`-pointer thunks; virtual inheritance adds runtime offset lookups and is banned on hot paths.

### CRTP, C++23 Deducing `this` & C++20 Concepts

**Curiously Recurring Template Pattern (CRTP)** achieves static polymorphism by templating a base on its derived class. **C++23 Deducing `this`** (explicit object parameters) eliminates the ugly `static_cast<Derived*>(this)` boilerplate altogether. Pair this with **C++20 Concepts** — which replaced unreadable Substitution Failure Is Not An Error (SFINAE / `std::enable_if_t`) — to constrain interfaces cleanly with one-line diagnostics and automatic "more-constrained overload wins" ordering:

```cpp
#include <algorithm>
#include <concepts>

template <class C>
concept Curve = requires(const C& c, double t) {
  { c.df(t) } -> std::convertible_to<double>;
};

// C++20 CRTP base vs C++23 Deducing this
struct PayoffBase {
  template <class Self>
  double pv(this const Self& self, const Curve auto& c,
            double spot, double t) {
    return self.payoff(spot) * c.df(t); // fully inlined
  }
};

struct Call : PayoffBase {
  double k;
  double payoff(double s) const {
    return std::max(s - k, 0.0);
  }
};
```

### `if constexpr`, Forwarding, Policies & `constexpr` Tables

- **`if constexpr` (C++17):** Evaluates a compile-time branch and **discards the untaken arm before instantiation**, replacing legacy tag-dispatch overload sets (`std::true_type`/`std::false_type`) when branching on traits inside one function.
- **Policy-Based Design:** Pricing kernels parameterize behavior as template policies — e.g., `MonteCarlo<Payoff, Curve, Rng, NumericT>`. Templating on `NumericT` lets the exact same engine run on `double` (spot price), a **dual number** (Algorithmic Differentiation Greeks), or a **SIMD batch** (`__m256d`) with zero code duplication.
- **Variadic Templates, Folds & Perfect Forwarding:** Parameter packs (`Args&&...`) combined with C++17 fold expressions (`(xs + ...)`) and `std::forward<Args>(args)...` power zero-overhead factories (`make_unique`, `emplace_back`). In a deduced context `T&&` is a **forwarding reference** governed by reference collapsing (`T& && → T&`, `T&& && → T&&`). Use `std::forward<T>` on forwarding references and `std::move` on concrete rvalue references; using `std::move` on a forwarding reference steals from the caller's lvalue.
- **Specialization trap:** Class templates support both full (`template<> struct Codec<Order>`) and partial (`template<class T> struct Codec<T*>`) specialization. **Function templates cannot be partially specialized** — overload them or delegate to a class template.
- **`constexpr` / `consteval` / `constinit`:** `constexpr` functions *may* execute at compile time; C++20 **`consteval`** *must* run at compile time (ideal for compile-time tick-size grids, discount-factor tables, and FIX/ITCH field-offset lookup tables); C++20 **`constinit`** guarantees static initialization without forcing immutability.

**The pragmatic desk hybrid:** Keep a thin `virtual` or `std::variant` boundary at the outer trade-dispatch edge (one indirect branch per RFQ or option ticket), then enter a fully templated, inlined inner loop over 1,000,000 Monte Carlo paths or market-data ticks. Use `final` on leaf classes to unlock compiler devirtualization when runtime polymorphism is needed.

---

## 4. STL Container Traps, Cache Layout & Allocators

On modern x86 servers, an L1 cache hit takes **~1 ns (~4 cycles)**, L2 takes **~4 ns**, L3 takes **~15 ns**, and Main Memory (DRAM) takes **~80–100 ns (~200 cycles)** — transferring 64-byte cache lines every trip. A single DRAM cache miss costs ~200 arithmetic instructions, which is why **physical memory layout beats Big-O** on real books.

```text
  CONTIGUOUS (vector, array, flat_map) — prefetched
  [ e0 | e1 | e2 | e3 | e4 | e5 | e6 | e7 ]  1 cache line

  NODE-BASED (std::map RB-tree, std::list) — ptr chasing
  [n0] ─► DRAM miss ─► [n1] ─► DRAM miss ─► [n2]

  CHAINED HASH (std::unordered_map) — bucket + heap nodes
  buckets[h] ─► [k0,v0] ─► [k1,v1]   (rehash = p99 spike!)
```

The C++ standard mandates reference stability across rehashes for `std::unordered_map`, effectively forcing **separate chaining with per-node heap allocations**. At high load factors, chains lengthen into multi-hop cache misses, and an unplanned rehash triggers an `O(n)` allocation storm mid-tick. Every serious HFT shop replaces it with an **open-addressing flat hash map** (Google Swiss Table `absl::flat_hash_map`, `ankerl::unordered_dense`, or Robin-Hood probing) where keys and values sit inline in a contiguous array.

| Container | Layout | Lookup / Insert | Quant Verdict |
|---|---|---|---|
| `std::vector` | Contiguous | `O(n)`* / `O(1)` amort. | Default; always `reserve` |
| `std::flat_map` | Sorted `vector` | `O(log n)` / `O(n)` | C++23; read-heavy tables |
| `std::map` | RB-tree nodes | `O(log n)` / `O(log n)` | Bank books; avoid in HFT |
| `unordered_map` | Chained nodes | `O(1)` avg / `O(n)` worst | Replace w/ flat hash map |

`*` `O(log n)` via `std::lower_bound` when sorted. For small fixed key sets (e.g., 25 FX pairs or NIFTY strikes indexed by integer tick offset), a raw `std::array<Level, N>` beats every map in `O(1)` with zero hashing and zero allocation.

### High-Signal STL Traps & Idioms

- **`reserve()` & iterator invalidation:** `std::vector` grows geometrically (2× on libstdc++/libc++, 1.5× on MSVC). Reallocation invalidates **all** iterators, pointers, and references. `unordered_map` rehash invalidates iterators (references survive). `map`/`list` only invalidate the erased element. Never erase inside a manual `for` loop with `++it` (UB) — use C++20 `std::erase_if(v, pred)`.
- **Small-Buffer Optimization (SBO):** `std::string` stores short strings inline (~15 B on libstdc++, ~22 B on libc++, `sizeof == 32 B`), so `"EURUSD"` or `"AAPL"` avoids the heap, while longer strings silently call `malloc`. On hot message structs, prefer fixed `char[8]` or `std::string_view`.
- **`std::function` vs templates:** `std::function` type-erases callables via heap allocation (when captures exceed SBO) plus an indirect call — commonly **5–10× slower** than a template callable or non-capturing lambda decayed to a raw function pointer.
- **`emplace_back` caveat:** Constructs in place (skipping temporary + move), **but bypasses `explicit` constructors** (e.g., `v.emplace_back(100)` silently constructs a `std::vector<int>` of size 100 inside a `vector<vector<int>>`).
- **Prefer `<algorithm>` & `<numeric>`:** A Volume-Weighted Average Price (VWAP) over `px` and `qty` vectors is two vectorizable lines: `std::inner_product(px.begin(), px.end(), qty.begin(), 0.0) / std::accumulate(qty.begin(), qty.end(), 0.0)`.

### Custom Allocators: Killing `malloc` Tail Latency

HFT engineers ban `malloc`/`new` on the hot path not because average `malloc` is slow (~30 ns), but because its **p99.9 tail is unbounded** (arena lock contention, heap fragmentation, `mmap` syscalls, page faults, and Translation Lookaside Buffer (TLB) misses — mitigated with explicit 2 MB `MAP_HUGETLB` huge pages while disabling Transparent Huge Pages (THP) compaction).

1. **Polymorphic Memory Resource (`std::pmr`, C++17):** Plug a stack-backed or pre-allocated `std::pmr::monotonic_buffer_resource` into `std::pmr::vector` or `std::pmr::unsynchronized_pool_resource` — zero heap calls while keeping standard STL containers:

```cpp
alignas(64) std::byte arena[64 * 1024];
auto* null_res = std::pmr::null_memory_resource();
std::pmr::monotonic_buffer_resource pool{
    arena, sizeof(arena), null_res};
std::pmr::vector<double> ticks{&pool};
ticks.reserve(4096); // O(1) pointer bump, zero malloc
```

2. **Bump / Arena Allocator:** Increment a pointer per allocation; reset the entire arena in `O(1)` at frame/tick end.
3. **Fixed-Block Slab / Object Pool:** Pre-allocate one contiguous array at startup, thread an intrusive free list through unused slots, and recycle objects via 32-bit indices + generation counters. Never freeing back to the OS also eliminates lock-free memory reclamation overhead on the hot path.

---

## 5. Build Tooling, Diagnostics & Live-Coding Drills

### Modern Quant Build & Diagnostic Pipeline

There is no JVM hiding the Application Binary Interface (ABI) or CPU ISA. Production quant repos standardize on **target-based CMake + Ninja + `ccache`**, with **Conan** (banks + internal Artifactory) or **vcpkg** / vendored third-party trees (HFT shops, often linked statically to eliminate Procedure Linkage Table (PLT) indirection and unlock whole-program inlining).

- **Target visibility:** Attach includes, compile features (`cxx_std_20`), and dependencies to targets via `PRIVATE` (impl only), `PUBLIC` (me + callers), or `INTERFACE` (header-only). Always enable `CMAKE_EXPORT_COMPILE_COMMANDS=ON` for `clangd` and `clang-tidy`.
- **Optimization flags:** `-O2` is the safe default; `-O3` enables aggressive vectorization and inlining (verify with `perf` that L1i instruction cache misses do not regress!). `-march=native` emits host AVX2/AVX-512 — **never deploy a `-march=native` binary to an older prod CPU** (causes `SIGILL`; pin `-march=skylake-avx512` or build on target). Add `-flto` (Link-Time Optimization) for cross-TU inlining, and **Profile-Guided Optimization (PGO)** + **BOLT** to lay out hot branches from real feed recordings. Remember `-DNDEBUG` strips `assert()`, so never place side effects inside an `assert`.

| Tool | What It Catches / Measures | Overhead / CI Use |
|---|---|---|
| `ASan` + `UBSan` | UAF, OOB, leaks, overflow | ~2×; every PR test run |
| `TSan` / `MSan` | Races / uninit reads | ~5–15×; separate CI job |
| `perf` / `valgrind` | IPC, `c2c` false share, leaks | Low (`perf`) / 20× dev |
| `godbolt` / GBench | Exact ASM, SIMD, p99 micro | Dev loop + regression |

Test pricing math with **GoogleTest** using `EXPECT_NEAR` (never `EXPECT_EQ` on floats) on model-independent invariants like put-call parity (`C − P == S − K·e^(−rT)`). Measure benchmarks with `benchmark::DoNotOptimize`, warmed caches, and **p50 / p99 / p99.9** latency distributions (e.g., HdrHistogram) while avoiding coordinated omission. Use `gdb ./exe core` for post-mortem analysis of production core dumps.

### Live-Coding Drill 1: Lock-Free SPSC Ring Buffer (C++20)

The canonical HFT whiteboard task (HRT, Optiver, IMC, Tower) connecting a market-data thread to a strategy thread with zero locks and zero Compare-And-Swap (CAS) loops:

```cpp
#include <array>
#include <atomic>
#include <cstddef>

template <class T, std::size_t N>
class SpscRing {
  static_assert(N >= 2 && (N & (N - 1)) == 0);
  static constexpr std::size_t kMask = N - 1;

 public:
  bool push(const T& v) noexcept {
    const auto h = head_.load(std::memory_order_relaxed);
    const auto next = (h + 1) & kMask;
    if (next == tail_.load(std::memory_order_acquire))
      return false; // full (1 slot kept empty)
    buf_[h] = v;
    head_.store(next, std::memory_order_release);
    return true;
  }

  bool pop(T& out) noexcept {
    const auto t = tail_.load(std::memory_order_relaxed);
    if (t == head_.load(std::memory_order_acquire))
      return false; // empty
    out = buf_[t];
    tail_.store((t + 1) & kMask,
                std::memory_order_release);
    return true;
  }

 private:
  alignas(64) std::atomic<std::size_t> head_{0};
  alignas(64) std::atomic<std::size_t> tail_{0};
  alignas(64) std::array<T, N> buf_{};
};
```

**Graded decisions to defend out loud:**
1. **`alignas(64)`** separates `head_` and `tail_` onto distinct cache lines (or `std::hardware_destructive_interference_size`), preventing **false sharing** (10–100× MESI ping-pong slowdown; verify with `perf c2c`).
2. **Power-of-two `N`** replaces a 20–40 cycle integer modulo with a single-cycle bitwise `& kMask`.
3. **Exact orderings:** Each side loads its *own* index `relaxed` (single writer), loads the *peer* index `acquire` (sees peer's prior writes), and publishes its own index `release` (flushes `buf_` write before advancing).
4. **Senior optimization follow-up:** Cache the peer's index in a non-atomic local member (`cached_tail_` on producer's cache line) and only perform the cross-core `acquire` load when the cached copy says full/empty — cutting cache-coherence traffic dramatically. For multi-producer queues, CAS loops, ABA tags, and memory reclamation, see [Concurrency & Parallelism Ch 04](../../concurrency-and-parallelism/01-foundations-and-memory-models/04-cpp-go-and-rust-memory-models.md).

### Live-Coding Drill 2: Fixed-Capacity Intrusive Slab Pool

Zero steady-state `malloc`, `O(1)` allocate/free, cache-contiguous storage, intrusive free list threaded directly inside free slots, and explicit placement `new` / destructor lifecycle:

```cpp
#include <cstddef>
#include <cstdint>
#include <new>
#include <utility>

template <class T, std::size_t N>
class SlabPool {
  union Slot {
    alignas(T) std::byte data[sizeof(T)];
    std::uint32_t next_free;
  };
  static constexpr std::uint32_t kEnd = ~std::uint32_t{0};

 public:
  SlabPool() noexcept {
    for (std::uint32_t i = 0; i + 1 < N; ++i)
      slots_[i].next_free = i + 1;
    slots_[N - 1].next_free = kEnd;
  }

  template <class... Args>
  T* create(Args&&... args) {
    if (free_head_ == kEnd) return nullptr; // exhausted
    std::uint32_t idx = free_head_;
    free_head_ = slots_[idx].next_free;
    return ::new (slots_[idx].data)
        T(std::forward<Args>(args)...);
  }

  void destroy(T* p) noexcept {
    if (!p) return;
    p->~T();
    auto idx = static_cast<std::uint32_t>(
        reinterpret_cast<Slot*>(p) - slots_);
    slots_[idx].next_free = free_head_;
    free_head_ = idx;
  }

 private:
  alignas(64) Slot slots_[N];
  std::uint32_t free_head_{0};
};
```

**Senior follow-up:** Return a 64-bit handle packing `{uint32_t index, uint32_t generation}` instead of raw `T*` to halve pointer footprint in order-book nodes and detect use-after-recycle bugs deterministically. In parallel Monte Carlo pools, also remember two rules: give every worker its own **per-thread RNG stream** and **padded local accumulator** (reduce once at the end), and always pass `std::launch::async` to `std::async` (default `async | deferred` can silently run serially on `.get()`).

---

## 6. Failure Modes, Lethal Traps & 60-Second Cheat Sheet

| Trap / Failure Mode | Root Cause | Fix / Production Rule |
|---|---|---|
| Non-`virtual` base dtor | `delete base_ptr` is UB; leaks | `virtual ~B()`; else `protected` |
| `std::move(const_obj)` | `const T&&` binds to `const T&` | Never `const` a movable local |
| `std::vector<bool>` | Bit-packed proxy, not contiguous | Use `vector<uint8_t>` / `bitset` |
| Static init order fiasco | Cross-TU global init unspecified | Meyers local static / `constinit` |
| `std::atomic<T>` locks | `sizeof(T) > 16B` uses mutex | `static_assert(is_always_lock_free)` |
| `~T() = default;` / no `noexcept` | Kills implicit move; `vector` copies | Rule of 0; mark moves `noexcept` |
| `volatile` for threads | I/O only; zero ordering (UB) | Always use `std::atomic<T>` |
| Dangling view / `[&]` | `string_view`/`span` outlives owner | Borrow only; capture `[=]` async |

**Exception-safety guarantees (interview triad):** *Basic* (no leaks, valid invariants), *Strong* (commit-or-rollback via copy-and-swap), *Nothrow* (`noexcept` — mandatory for destructors, `swap`, and move operations; throwing from a `noexcept` function or during stack unwinding calls `std::terminate`).

### 60-Second Quant C++ Cheat Sheet

```text
  HOT-PATH GOLDEN RULES (HFT RUBRIC)
  1. Ownership : Rule of 0 → unique_ptr → Pool idx handle
  2. Lifetime  : noexcept moves; never return std::move(x)
  3. Dispatch  : CRTP / Deducing this / Concepts > virtual
  4. Errors    : std::expected<T,E> on hot path (no throw)
  5. Containers: vector::reserve / flat_map / Swiss Table
  6. Memory    : Zero malloc steady-state; pmr / SlabPool
  7. Atomics   : alignas(64) + acq/rel; volatile != atomic
  8. Tooling   : ASan+UBSan, TSan, perf c2c, Godbolt, PGO
```

**The 8-question rubric interviewers ask on every live drill:** (1) Big-O *and* constant factor? (2) Where does it allocate — can steady-state be zero-alloc? (3) How many 64-byte cache lines per op? (4) Who is the single writer under concurrency? (5) Failure modes (full, empty, malformed, overflow)? (6) How do you test it (ASan/UBSan/TSan, fuzzing, deterministic replay)? (7) Which `perf` counters and tail percentiles (`p99.9`) do you measure? (8) What breaks at 10× message rate?

---

← [08. Numerical Pricing: Monte Carlo, PDEs & AAD](08-numerical-pricing-monte-carlo-and-pde-methods.md) · [Index](../README.md) · Next: [10. Quant Python, SQL & KDB+/q Data Stack →](10-quant-python-sql-and-kdb-q-stack.md)
