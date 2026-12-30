← [09. Garbage Collection & Modern JVM Collectors](09-garbage-collection-and-modern-jvm-gcs.md) · [Index](../README.md)

# 10. Object Models, WebAssembly & Compiler Practice

> **An object model prices language semantics in bytes and cache misses; WebAssembly turns isolation into a linear-time compile-time proof; and a working compiler is built on an unoptimized oracle plus a verifier after every pass.** Together, they connect how values live in silicon, how untrusted polyglot code runs at microsecond startup, and how to engineer a compiler that never silently miscompiles.

---

## 1. The Engineering Problem

Three recurring systems failures live at the seam between language semantics, runtime layout, and compiler engineering:

- **The invisible heap multiplier.** Storing 1,000,000 `(int, int)` pairs is 8 MB of payload, yet Java's `HashMap<Integer, Integer>` consumes **72.3 MB** (9.0×): 32 B per `HashMap$Node`, two 16 B boxed `Integer`s, and 8.2 B of bucket table per entry. Every byte buys a runtime promise—identity, locking, nullability, or Garbage Collection (GC) metadata—making every object model a trade between **per-object metadata vs. per-operation work**.
- **The in-process isolation trilemma.** Running untrusted tenant or plugin code inside a checkout path, proxy, or edge node forces an ugly choice: OS containers start in 20–200 ms with tens of MB of overhead, native `.so` plugins crash the host on any memory bug, and scripting VMs run 5–50× slower.
- **Silent compiler corruption.** Reading Static Single Assignment (SSA) or register allocation papers is easy; shipping a pass that never miscompiles the seventeenth loop is hard. Compiler bugs rarely crash where they happen—they violate an invariant two passes earlier and alter output silently.

Every language places values on a four-rung **Representation Ladder**:

| Rung | Layout | Cost | Buys / Loses |
|---|---|---|---|
| R0 Immediate | Raw machine word | 0 B, 0 loads | Fast; no null/id |
| R1 Tagged | Payload + tag bits | 1–3 bits, mask | No heap; less range |
| R2 Boxed | Ptr → header+data | 8–16 B + miss | Identity, GC, locks |
| R3 Flattened | Inline fields | Copy on write | Cache density, no id |

---

## 2. The Mental Model in One Picture

```text
  1. OBJECT MODELS (Language Semantics → Cache Lines)
  ┌───────────────────────────────────────────────────┐
  │ C/C++/Rust: R0/R3, 0 B hdr, vptr or fat ptr       │
  │ JS/Lua/Py:  R1 Smi/NaN-box (8 B) or R2 PyObject   │
  │ JVM 25-27:  8 B compact hdr + 32 GB oops → R3     │
  └────────────────────────┬──────────────────────────┘
                           ▼
  2. WEBASSEMBLY (Portable Compile-Time Sandbox)
  ┌───────────────────────────────────────────────────┐
  │ Structured bytecode → 1-pass O(n) validation      │
  │ Linear mem (8 GiB guard) + WasmGC + WIT/WASI 0.3  │
  │ ~5 us pooled init · ~1.3-2.4x native · zero UB    │
  └────────────────────────┬──────────────────────────┘
                           ▼
  3. COMPILER PRACTICE (Total Functions + Oracle)
  ┌───────────────────────────────────────────────────┐
  │ Stage 1..6: Lex → Parse → Types → IR/SSA → RA/JIT │
  │ Guard every pass: Verifier + AST Oracle + Fuzzer  │
  └───────────────────────────────────────────────────┘
```

---

## 3. How It Actually Works

### 3.1 Systems Layouts: C/C++ Padding, Inheritance & Rust Niches

Hardware loads memory on natural boundaries: a field of width `S` aligns to an address divisible by `S`, and struct size rounds up to the largest field alignment. C and C++ Application Binary Interfaces (ABIs) forbid reordering struct fields, so declaration order directly controls footprint:

```text
  C struct Bad  { char a; double b; char c; int d; };
  [a][7B pad][   b (8B)   ][c][3B pad][ d(4B) ] = 24 B

  C struct Good { double b; int d; char a; char c; };
  [   b (8B)   ][ d(4B) ][a][c][2B pad]         = 16 B
```

Reordering fields largest-to-smallest cuts size by **33%** with zero semantic change.

**C++ inheritance & dispatch.** Polymorphic classes prepend a hidden virtual-table pointer (`vptr`, 8 B) pointing to a per-class read-only `vtable` holding method pointers, Run-Time Type Information (RTTI), and an offset-to-top word:

- **Single inheritance:** subclasses inherit the exact prefix of slots, so virtual calls compile to `*(obj->vptr[slot])(obj)`.
- **Multiple inheritance:** `class C : public A, public B` embeds `A` (`vptr_A`) at offset `0` and `B` (`vptr_B`) at offset `sizeof(A)`. Calling an overridden `B` method via a `B*` hits a **`this`-pointer adjustment thunk** in `B`'s secondary vtable that subtracts `sizeof(A)` from `this` before jumping to `C::method`.
- **Virtual inheritance:** diamond bases (`virtual public Base`) add a `vbase` offset lookup in the vtable so `D` shares one `Base` subobject at the cost of an extra indirection.

**Rust's zero-header model.** Default `#[repr(Rust)]` structs carry **0 B headers** and let the compiler reorder fields to eliminate padding (`#[repr(C)]` opts into C layout). Polymorphism is opt-in and paid per pointer, not per object:

```text
  C++ Multiple Inheritance (vptr inside every object)
  [vptr_A][ A fields ][vptr_B][ B fields ][ C fields ]
     │                  └→ B vtable → thunk(this-=off)
     └→ A vtable

  Rust Fat Pointer & Niche (0 B object header)
  &dyn Trait (16 B): [ data_ptr (8B) │ vtable_ptr(8B) ]
  &[T] slice (16 B): [ data_ptr (8B) │ len (8B)       ]
  Option<&T>  (8 B): [ 0 = None, non-null = Some(&T)  ]
```

- **Zero-Sized Types (ZSTs):** `()`, unit structs, and `PhantomData<T>` take **0 bytes** (`[(); 1_000_000]` is 0 B), so `HashSet<K>` wraps `HashMap<K, ()>` with zero value overhead.
- **Niche optimization:** enums pack discriminants into invalid payload bit patterns—`Option<&T>` and `Option<NonZeroU64>` are **8 B** (0 = `None`), and `Option<bool>` is **1 B** (`2` = `None`).

### 3.2 JVM Object Model, Compact Headers, Compressed OOPs & Valhalla

HotSpot puts metadata inside every heap object because four subsystems demand it: **type** (`Klass` pointer for dispatch, `checkcast`, GC scan), **lock state** (2 tag bits + stack/monitor pointer), **identity hash** (31 bits, computed lazily and stored so it survives moving GC), and **GC metadata** (4-bit promotion age, forwarding pointer).

Removing biased locking in JDK 18 freed 27 bits in the 64-bit Mark Word. Project Lilliput merged the Mark Word and 32-bit Klass Pointer into one 64-bit **Compact Object Header**—product in **JDK 25 LTS (JEP 519)** and **ON by default in JDK 27 (JEP 534)**:

```text
  LEGACY JVM HEADER (12 B + pad)
  ┌──────────── 64-bit Mark Word ────────────┐┌─Klass─┐
  │ unused(25) hash(31) age(4) lock_tag(2).. ││ 32 b  │
  └──────────────────────────────────────────┘└───────┘

  COMPACT HEADER (8 B: JEP 519 JDK 25 / JEP 534 JDK 27)
  ┌─────────────────── 64 bits ───────────────────────┐
  │ klass(22) │ hash(31) │ vh(4) │ age(4) │sf│ tag(2) │
  └───────────────────────────────────────────────────┘
  klass_addr = (narrow_klass << 10) + class_space_base
  (2^22 ≈ 4.2 M class blocks in 4 GB class space)
```

Compact headers cut real-world heap usage by **10–22%** and CPU by **~8%** (OpenJDK SPECjbb2015 and Amazon fleet runs). Because objects round up to 8-byte alignment, savings depend on shape: `{ int a; int b; }` shrinks `24 B → 16 B` (−33%), `Order` (`long`, `double`, `int`, 2 refs, `boolean`, `byte`) drops `48 B → 40 B` (−17%), while `{ long v; int w; }` stays `24 B` because `w` already filled the legacy 4-byte gap.

**Compressed Ordinary Object Pointers (Compressed OOPs).** Since JVM objects are 8-byte aligned, the low 3 address bits are zero. HotSpot stores 32-bit slot indices decoded via one shift (folded into x86-64 `[r12 + rax*8]` or ARM64 `add ... uxtw #3`):

```text
  native_addr = heap_base + (narrow_oop << 3)
  max_reach   = 2^32 slots × 8 B/slot = 32 GB
```

- **The 32 GB cliff:** crossing `-Xmx31g` → `-Xmx33g` turns off compressed OOPs, widening every reference from 4 B to 8 B (+15–25% footprint) and often leaving *less* usable heap. Raising `-XX:ObjectAlignmentInBytes=16` reaches 64 GB but rounds every 24 B object to 32 B (+29% on `Long[]`).
- **ZGC exception:** Generational ZGC reserves upper pointer bits for colored-pointer metadata and **never supports compressed OOPs** (+15–30% footprint trade for sub-ms pauses; see [Ch 09](09-garbage-collection-and-modern-jvm-gcs.md)).

**Arrays, Strings, cache lines & dispatch.** Arrays add a 4 B length (`align8(H + 4 + n × elem)`): `Integer[1000]` uses **20,016 B** vs **4,016 B** for `int[1000]` (**5.0×**), forces `O(n)` GC reference tracing instead of `O(1)` noscan, runs `aastore` covariance checks + write barriers, and slows **3.4×** (0.69 → 2.37 ns/elem) once boxes scatter out of allocation order.

```text
  HashMap<Integer,Integer> (1,000 entries, legacy 12 B)
  ├─ Node[] table (2048 × 4 B + hdr) ......  8,208 B
  ├─ 2,000 × Integer (16 B each) .......... 32,000 B
  ├─ 1,000 × HashMap$Node (32 B each) ..... 32,000 B
  └─ HashMap shell ........................     48 B
  Total = 72,256 B (72.3 B/entry vs 8 B payload = 9.0x)
```

Likewise, `double[1000][1000]` allocates 1,001 separate objects vs one flat `double[1_000_000]`. Compact Strings (`byte[]` + 1 B `coder` since JDK 9) halve Latin-1 string payloads (20–30% of typical heaps), and `-XX:+UseStringDeduplication` merges equal backing arrays during GC.

- **Struct-of-Arrays (SoA) vs Array-of-Structs (AoS):** scanning 2 of 7 particle fields in parallel primitive arrays fetches 16 B/item instead of 64–128 B/item (**5.0× faster**); touching 6 of 7 fields shrinks the win to **1.5×**.
- **False sharing:** atomic read-modify-writes (`getAndAdd`) on adjacent `long`s in one 64 B cache line stall **3.4×** (2 threads) to **5.4×** (4 threads). `LongAdder` and `@Contended` pad hot fields by **128 B** (2× line width to defeat Intel's adjacent-line prefetcher).
- **Virtual dispatch & the third class:** `invokevirtual` does 2 loads (`obj → klass → vtable[slot]`); `invokeinterface` linearly scans an `itable`. HotSpot C2 speculatively inlines 1 (monomorphic) or 2 (bimorphic) types; at **≥ 3 receiver types (megamorphic)**, inlining stops and calls slow **3–15×** (1.11 → 16.57 ns/call on small bodies). A `static final VarHandle`/`MethodHandle` folds to a ~1 ns direct load, while an instance-field `VarHandle` or reflection costs ~9 ns.

**Project Valhalla (R3 for Java).** **JEP 401 ("Value Objects", preview targeting JDK 28+)** introduces identity-free `value class` / `value record` types. Without identity or locks, the JIT **scalarizes** locals into registers and **flattens** small (≤ 64-bit, atomic tear-free) values inline:

```text
  TODAY: Point[] (boxed)        VALHALLA: value Point[]
  [ref][ref][ref]               ┌─────┬─────┬─────┐
    │    │    │                 │ x y │ x y │ x y │
    ▼    ▼    ▼                 └─────┴─────┴─────┘
  [hdr|xy][hdr|xy][hdr|xy]      24 B · 1 obj · 0 hops
  60 B · 4 objs · 3 hops        (atomic <= 64-bit first)
```

### 3.3 Dynamic Value Representations: Smis, NaN-Boxing & Shapes

Dynamically typed engines pack integers, floats, booleans, and pointers into a uniform machine word, trading per-object headers against bit-level tagging:

| Runtime | Type Location | Header Overhead |
|---|---|---|
| Rust / C | Static (compile time) | 0 B |
| Go | Span bitmap (>512 B: ptr) | 0 B small, 8 B >512 B |
| HotSpot (JDK 25+) | 22 bits in Mark Word | 8 B compact (12 B old) |
| V8 / CPython | Map ptr / `ob_type` | 4 B / 16 B (~32 B FT) |

- **Tagged pointers & V8 Small Integers (Smis):** reserve the lowest bit as a tag. V8 encodes an unboxed 31-bit signed int inline when tag = `0` (`val << 1`), and a 4 B compressed heap pointer (within a 4 GB cage) when tag = `1`.
- **NaN-Boxing (LuaJIT, SpiderMonkey, JavaScriptCore):** an IEEE-754 `f64` quiet `NaN` (`0x7FF8…`–`0x7FFF…`) leaves **51 unused payload bits**. Because 64-bit CPUs use 48-bit user virtual addresses, engines pack a **3-bit type tag + 48-bit pointer or 32-bit int** inside the quiet NaN—letting native `f64` math run with zero untagging:

```text
  IEEE-754 f64 (native double, any non-NaN bit pattern)
  ┌─┬───────────┬─────────────────────────────────────┐
  │s│ exp(11)   │           mantissa (52 bits)        │
  └─┴───────────┴─────────────────────────────────────┘

  NaN-BOXED VALUE (quiet NaN prefix + tag + 48-b ptr)
  ┌──────────────┬───┬────────────────────────────────┐
  │ 0xFFF8 (13b) │tag│   48-bit ptr / i32 / bool      │
  └──────────────┴───┴────────────────────────────────┘
```

- **Full Boxing (CPython):** every value is a heap `PyObject`. Classic Global Interpreter Lock (GIL) builds carry a 16 B header (`ob_refcount` + `ob_type`), making a boxed `int` (`PyLongObject`) **24–28 B** and a `float` 24 B. Free-threaded CPython (3.13+) expands the header to **~32 B** (`ob_tid`, `ob_mutex`, split biased refcounts)—concurrency is paid in object headers.
- **V8 Hidden Classes (Maps/Shapes) & Dictionary Mode:** objects built in identical property order walk a shared transition tree assigning fixed offsets, so Inline Caches (ICs) compile `obj.y` to a `Map` check + `[obj + 16]`. Deleting a property (`delete obj.x`), varying insertion order, or overflowing in-object slack drops the object into **Dictionary Mode** (a hash table), slowing accesses 5–20×:

```text
  Map0 {} ──+x@12──► Map1 {x} ──+y@16──► Map2 {x,y}
                                              │
                         delete obj.x ────────▼
                                  Dictionary Mode (hash)
```

### 3.4 WebAssembly: Validation, Guard Pages, WasmGC & WASI 0.3

WebAssembly (Wasm 3.0 W3C standard, machine-checked via SpecTec) is a portable stack-machine bytecode designed for **single-pass `O(n)` validation**, **streaming compilation**, and **zero Undefined Behavior (UB)**—every instruction produces a value or traps.

**Single-pass validation & Control-Flow Integrity (CFI).** The binary mandates a fixed section order (`Type → Import → Function → … → DataCount → Code → Data`) so all signatures precede function bodies. Control flow is strictly **structured** (`block`, `loop`, `if`, `try_table`) with branches naming enclosing **label depths**:

- **Reducibility theorem:** backward edges (`br` to `loop`) can only name an enclosing `loop`, so every loop header lexically dominates its back-edge source—**every valid Wasm CFG is reducible**. Validation takes one pass at **~1 GB/s/core** (type stack + control stack + `Unknown` polymorphic sentinel after `br`/`return`). Baseline JITs (V8 Liftoff, Wasmtime Winch) compile in one pass with no CFG build, while LLVM frontends rewrite irreducible `goto`s via Stackifier/Relooper into a `br_table` loop (5–20% slowdown when triggered).
- **Unforgeable control flow:** the call stack, return addresses, and locals live outside linear memory. `call_indirect` validates callee types against a typed function table at runtime; Wasm 3.0 `call_ref` proves typed function references statically.

**Linear Memory Sandboxing via Guard Pages.** Naive bounds checks (`ea = u32_addr + u32_offset; if ea + w > size trap`) cost **1.2–1.8×**. On 64-bit hosts, engines reserve **8 GiB of virtual address space** per 32-bit memory via `mmap(PROT_NONE)`:

```text
  +0           +cur_size    +4 GiB        +8 GiB
  ├────────────┼────────────┼─────────────┤
  │ Commit RW  │ Unmapped   │ Guard Page  │
  │ (e.g.16MB) │ (PROT_NONE)│ (PROT_NONE) │
  └────────────┴────────────┴─────────────┘
  u32 addr (< 2^32) + u32 offset (< 2^32) < 2^33 (8 GiB)
  ⇒ Any OOB access hits PROT_NONE → MMU SIGSEGV → trap
  ⇒ ZERO explicit bounds-check instructions emitted!
```

When guard pages do not apply (32-bit hosts or Wasm 3.0 `memory64`, where `i64` breaks `< 2³³`), engines emit explicit bounds checks plus Spectre-hardening `cmov` index clamps.

**WasmGC, Component Model & WASI 0.3.** Production-ready across V8, SpiderMonkey, Safari (~92% browser traffic), and Wasmtime, **WasmGC** adds host-managed `struct`, `array`, and unboxed `i31` references with `rec`-group iso-recursive subtyping.

Dart/Flutter, Kotlin/Wasm (~100 KB), and Java (TeaVM) compile directly to host GC objects instead of bundling a multi-MB collector inside linear memory—whereas Rust/C ship 2–30 KB and standard Go `gc` bundles ~2 MB of GC+scheduler (TinyGo cuts that to 20–200 KB). For browser sync-over-async calls, **JavaScript Promise Integration (JSPI)** performs native stack switching, replacing legacy binary-rewriting Asyncify (2× bloat).

Above core Wasm, the **Component Model** pairs **WebAssembly Interface Types (WIT)**—typed records, variants, lists, and lifetime-tracked `resource` handles (`own<T>`/`borrow<T>`)—with a **Canonical ABI** (`wit-bindgen`) for zero-serialization polyglot composition across Rust, Go, JS, and Python:

```text
  ┌───────────────────────────────────────────────────┐
  │ WIT World (wasi:http/proxy, cli, fs, sockets)     │
  ├───────────────────────────────────────────────────┤
  │ WASI 0.3.0 (June 11, 2026) — Canonical ABI        │
  │   native: async func · stream<T> · future<T>      │
  │   (kills WASI 0.2 poll-loop "sandwich problem")   │
  ├───────────────────────────────────────────────────┤
  │ Core Wasm 3.0 (Linear Mem + WasmGC + Multi-Value) │
  └───────────────────────────────────────────────────┘
```

**WebAssembly System Interface (WASI)** enforces capability-based security (no ambient `open()`, only host-preopened directories). **WASI 0.3.0 (ratified June 11, 2026; Wasmtime 46+)** embeds `async func`, `stream<T>`, and `future<T>` directly into the Canonical ABI, eliminating WASI 0.2's `wasi:io/poll` "sandwich problem" of manual polling shims across host-guest async boundaries.

### 3.5 Compiler Builder's 6-Stage Roadmap & Verification Playbook

A real optimizing compiler and baseline JIT fits in **~3,000 lines** (50–70 hours) when scoped to a frozen `int`/`bool` language and built as six total functions with `--emit=<stage>` dumps:

```text
  source ──► [1. Lex + Pratt] ──► [2. Types + Oracle]
                                       │       │
                    golden diff ◄──────┘       ▼ (truth)
                                         AST Interpreter
  [3. CFG + SSA] ──► [4. SCCP + DCE] ───────►  ▲
        │                  │                   │ match
        ▼                  ▼                   │ stdout!
  [CFG+SSA Verifier] [5. Linear Scan] ─► [6. GC + JIT]
```

| Stage | Build | Core Algorithm / Check |
|---|---|---|
| 1. Front End | Lexer + Pratt Parser | Maximal munch; `lbp` L vs `lbp-1` R |
| 2. Semantics | Types + **AST Oracle** | 2-pass fns, `ERROR` type, 150-LoC eval |
| 3. IR / VM | 3-Addr CFG+SSA or VM | Iter `idom`, Cytron DF, CFG+SSA verify |
| 4. Opt Passes | SCCP + SSA DCE | `⊤→c→⊥` lattice ignoring dead phis |
| 5. Back End | Out-of-SSA + RegAlloc | Split crit edges, linear scan, ABI asm |
| 6. Runtime | Mark-Sweep GC + JIT | Stack maps; `mmap(RW)`→`RX` + I-cache |

- **Stages 1–2 (Build the oracle first):** Assert lexer lossless round-trip (`Σ(trivia + text) == source`), parser idempotence (`parse(print(parse(s))) == parse(s)`), and cap nesting depth against `((((...` stack overflows. Write the 150-line **tree-walking AST interpreter** in Stage 2; it defines ground truth for every subsequent stage.
- **Stages 3–4 (Verify after every pass):** Emit loop preheaders during lowering and run a **CFG verifier** (non-empty blocks, single trailing terminator, symmetric pred/succ) plus an **SSA verifier** (single def, positional phi arity over `List` preds, defs dominate uses and phi args at *predecessors*). Implement **Sparse Conditional Constant Propagation (SCCP)** (`⊤ → c → ⊥`, ignoring unexecutable phi edges) + SSA mark-sweep **Dead Code Elimination (DCE)**; verify pass idempotence (`opt(opt(IR)) == opt(IR)`).
- **Stages 5–6 (Spills, W^X & I-cache):** Destroy SSA by splitting critical edges and sequentializing parallel copies with a scratch register (avoiding swap/lost-copy bugs). Extend linear-scan intervals across loop back-edges, and torture-test spills at **`NREGS=2` and `NREGS=1`**. In Stage 6, compile hot loops on back-edge thresholds into `mmap(PROT_READ|PROT_WRITE)` → `mprotect(PROT_READ|PROT_EXEC)` (**W^X**, never `RWX`) and flush the instruction cache on ARM64 (`__builtin___clear_cache`). Dropping bytecode dispatch accelerates a 24.6 ns/iter switch VM (16.6 ns/iter computed-goto) to **0.68 ns/iter** (**36×**, matching `gcc -O2`; callable from Java with zero JNI via JDK 22+ Foreign Function & Memory (FFM) `Linker`/`MemorySegment`).
- **Differential testing & fuzzing:** Generate 100,000+ terminating random programs (fixed loop bounds `K ≤ 50`, non-zero divisors) and assert `stdout(AST) == stdout(Stage S)`. Bisect failing seeds across `--emit` stages, bisect inside passes (`-opt-bisect-limit=N`), and shrink greedily (C-Reduce style). Production compilers scale this workflow with **Csmith** (UB-free random C fuzzing), **YARPGen** (loop/vectorization differential fuzzing), and **Alive2** (SMT formal translation validation for LLVM IR).

---

## 4. In Production & Live Inspection

| System | Mechanism | Production Metric |
|---|---|---|
| JDK 25–27 / Amazon | Compact Object Headers | −10–22% heap, −8% CPU |
| Fastly Compute | Wasmtime pooling + COW | ~5 µs init, ~35 µs cold |
| Cloudflare Workers | V8 isolates (`workerd`) | Wasm in isolate, 3/10 MiB |
| Envoy / Shopify | Proxy-Wasm / Functions | Fuel/epoch budgets, safe |

Wasmtime's **pooling allocator** pre-reserves 8 GiB virtual slots at startup, maps `.rodata`/`.data` Copy-on-Write, and resets dirty pages on drop with zero `memset`:

```text
  WASMTIME POOLING LIFECYCLE (~5 us per instance)
  1. Grab pre-reserved 8 GiB VA slot ........ ~0.3 us
  2. COW-map .rodata/.data from image ....... ~2.0 us
  3. Init globals + funcref table ........... ~1.0 us
  4. Drop: madvise(MADV_DONTNEED) dirty pages (0 memset)
```

Wasmtime ships three compilers—**Cranelift** (optimizing SSA), **Winch** (one-pass baseline), and **Pulley** (portable bytecode interpreter for JIT-banned hosts)—while V8 tiers **Liftoff** (baseline) → **Turboshaft** (CFG-based optimizing). Use **epochs** (~0% overhead) for timeouts and **fuel** (~10–20% overhead) for deterministic metering. On the JVM, since JEP 486 removed `SecurityManager` in JDK 24, pure-Java **Chicory** (AOT Wasm → JVM bytecode) provides an in-process sandbox with zero JNI.

### Live Inspection Recipes

```bash
# 1. Inspect JVM object layout, headers & heap bloat
java -jar jol-cli.jar internals -cp app.jar com.acme.Order
jcmd <pid> GC.class_histogram | head -30
java -XX:+UseCompactObjectHeaders -Xmx31g -jar app.jar

# 2. Trace HotSpot JIT tiers, inlining & deopt traps
java -XX:+PrintCompilation \
     -XX:+UnlockDiagnosticVMOptions \
     -XX:+PrintInlining -XX:+LogCompilation app.Main
grep uncommon_trap hotspot_pid*.log
```

```bash
# 3. Inspect, shrink, snapshot & profile WebAssembly
wasm-tools objdump app.wasm         # per-section bytes
wasm-tools validate --features=all app.wasm
wasm-opt -Oz --strip-debug -o app.opt.wasm app.wasm
twiggy dominators app.opt.wasm      # bloat retainers
wizer --allow-wasi -o pre.wasm app.wasm  # init snapshot
wasmtime compile -O opt-level=2 app.wasm -o app.cwasm
wasmtime explore app.wasm -o explore.html # wasm <-> asm
```

```bash
# 4. Read real compiler output & bisect your own passes
gcc -O2 -S -o - bench.c             # check no folding
objdump -d hello | less             # check prologue/ABI
minic --run-ir --opt --verify seed48213.mini
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **Do not cross `-Xmx31g` casually:** jumping to `-Xmx33g` disables Compressed OOPs and can shrink usable heap. Scale horizontally with two 30 GB JVMs unless running ZGC (where compressed OOPs are already off).
- **Never hardcode JVM field offsets:** Compact Headers (JDK 25–27) and JDK 15+ gap-filling break `sun.misc.Unsafe` offsets; migrate to `static final VarHandle` and FFM `MemorySegment`.
- **Autoboxing hides inside `Map.get(int)`:** looking up primitive keys in `Map<Integer, Integer>` allocates a 16 B box per call (~434 MB/s garbage, 30× slower than primitive arrays). Use `fastutil`/Agrona primitive maps on hot paths; do not rewrite cold domain objects into SoA.
- **False-sharing microbenchmarks lie:** plain stores hide MESI ping-pong behind store-buffer coalescing (0× measured penalty); only atomic read-modify-writes or `volatile` visibility expose the 3.4–5.4× cliff.
- **Wasm protects the host, not the guest:** linear memory lacks ASLR, page permissions, and stack canaries by default. Always pass `-Wl,--stack-first` so shadow-stack overflow traps at address `0` instead of silently corrupting `.data`.
- **Wasm performance cliffs:** avoid `memory64` unless you need > 4 GiB (loses guard pages, +1.2–1.8× overhead); batch data across JS↔Wasm (or use `wasm:js-string` builtins); never benchmark with Chrome DevTools open (forces Liftoff tier 0) or inside one giant `main()` loop (V8 has **no On-Stack Replacement (OSR) for Wasm**). Re-wrap JS `Uint8Array` views after any `memory.grow` (old `ArrayBuffer` detaches).
- **Skip Wasm for trusted peak-throughput batch:** reserved base/context registers and the 128-bit SIMD cap leave Wasm ~1.3–2.4× slower than native (2–4× behind AVX-512 kernels).
- **Compiler builder's top traps:** skipping ARM64 I-cache flush in a JIT (1-in-100 heisenbug), iterating `HashMap` in `--emit` dumps (flapping golden diffs—use `LinkedHashMap`), and benchmarking constant-folded loops without `noinline`/JMH `Blackhole`.

| Symptom | Likely Root Cause | First Action |
|---|---|---|
| Heap jumps at `-Xmx33g` | Compressed OOPs disabled | Cap `-Xmx31g` or verify flags |
| JS `detached ArrayBuffer` | `memory.grow` invalidated view | Re-wrap `memory.buffer` |
| Wasm `unreachable` trap | Rust `panic=abort` / C `abort` | Rebuild with debug/panic hook |
| Compiler fails on loop | Missing loop interval extend | Run suite with `NREGS=2` |

---

## 6. 60-Second Cheat Sheet

- **Five JVM layout numbers:** **16 B** min object (8 B compact header in JDK 25–27 via JEP 519/534), **72 B** per `HashMap<Integer, Integer>` entry, **64 B** cache line (128 B `@Contended` pad), **~31 GB** compressed-OOP ceiling (off on ZGC), and **3** receiver classes where C2 inlining dies.
- **Systems vs. dynamic values:** C/C++ align fields in order and use `vptr`/`vtable` (+ `this` thunks in multiple inheritance); Rust reorders fields, uses 16 B `&dyn Trait` fat pointers, 0 B ZSTs, and niche-packs `Option<&T>` into 8 B; dynamic engines use V8 Smis, 64-bit IEEE-754 **NaN-boxing** (48-bit ptr + 3-bit tag), and V8 Hidden Classes (never `delete` into Dictionary Mode).
- **Wasm security & speed:** Structured control flow guarantees reducible CFGs and 1-pass `O(n)` validation (~1 GB/s); an **8 GiB `PROT_NONE` guard reservation** eliminates 32-bit bounds-check instructions via `SIGSEGV` traps; pass `-Wl,--stack-first` to protect guest `.data`.
- **Modern Wasm stack:** **WasmGC** removes bundled multi-MB collectors for Dart/Kotlin/Java; **WIT + Component Model** enables zero-serialization polyglot composition; **WASI 0.3.0 (June 11, 2026)** puts native `async func`, `stream<T>`, and `future<T>` into the Canonical ABI.
- **Wasm's edge superpower is instantiation:** Wasmtime's pooling allocator + Copy-on-Write images start instances in **~5 µs** (vs 20–200 ms containers), trading ~1.3–2.4× peak throughput for microsecond multi-tenant sandboxing.
- **How to build a compiler that works:** Freeze a tiny language, write a **150-line AST oracle** in Stage 2, run **CFG + SSA verifiers** after every pass, torture-test linear scan at **`NREGS=2`**, enforce **W^X + ARM64 I-cache flush** in your JIT, and fuzz differentially (Csmith/YARPGen/Alive2).

← [09. Garbage Collection & Modern JVM Collectors](09-garbage-collection-and-modern-jvm-gcs.md) · [Index](../README.md)
