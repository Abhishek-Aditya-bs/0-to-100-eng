← [06. Instruction Selection & Register Allocation](06-instruction-selection-and-register-allocation.md) · [Index](../README.md) · Next: [08. Interpreters, Bytecode VMs & JIT Compilers →](../04-runtimes-jit-and-gc/08-interpreters-bytecode-vms-and-jit-compilers.md)

# 07. Instruction Scheduling, Peephole & ABIs

> **The back end finishes two opposite jobs: ordering and rewriting instructions to feed silicon pipelines without triggering register spills, then freezing bytes into an Application Binary Interface (ABI) protocol so strangers, linkers, unwinders, and profilers can interact with them safely.**

---

## 1. The Engineering Problem

After [06. Instruction Selection & Register Allocation](06-instruction-selection-and-register-allocation.md) picks machine opcodes and physical registers, two senior-engineer intuitions break down in production.

First, **instruction count is not execution time**. On an Arm Neoverse-N1 core (2.96 GHz, 4-wide decode, ~160-entry Reorder Buffer (ROB)), running the exact same count of Fused Multiply-Add (`fmadd`) instructions speeds up **5.8×**—from 3.990 to 0.684 cycles/op—simply by splitting one serial dependence chain into eight independent chains.

Yet turning GCC's instruction schedulers completely off changes real kernels (`matmul`, Horner polynomial) by under 2% on that Out-of-Order (OoO) core, while spreading 512 tiny functions across `.text` with `-falign-functions` from 4 B to 4096 B slows calls by **14.5×** (9.08 → 131.75 cycles/call). Static scheduling still pays heavily wherever hardware lacks a deep ROB: in-order Arm/RISC-V cores, Very Long Instruction Word (VLIW) Digital Signal Processors (DSPs), and GPUs.

Second, **code must be callable by strangers**. Every earlier compiler phase enjoyed freedom—any legal tiling, coloring, or topological order works. Code emission obeys an Application Binary Interface (ABI): a rigid fixed-point coordination protocol with zero runtime checks. Disagree by one register slot, struct alignment rule, or stack frame convention and nothing throws an error—the program silently corrupts memory.

---

## 2. The Mental Model in One Picture

The back-end finale transforms a local machine-code stream into an interoperable binary governed by four layered contracts:

```text
  Post-ISel Machine IR (virtual regs, unordered DAG)
         │
         ▼
  ┌───────────────────────────────────────────────────┐
  │ 1. Pre-RA Scheduling (pressure-aware / sched1)    │
  │ 2. Register Allocation (assigns physical regs)    │
  │ 3. Post-RA Scheduling + Peephole + Code Layout    │
  │ 4. Prologue / Epilogue & ABI Contract Emission    │
  └────────────────────────┬──────────────────────────┘
                           ▼
  ┌───────────────────────────────────────────────────┐
  │ FOUR BINARY CONTRACTS                             │
  ├───────────────────────────────────────────────────┤
  │ Calling Convention │ arg regs, stack, red zone    │
  │ (never enforced)   │ violations = silent crash    │
  ├────────────────────┼──────────────────────────────┤
  │ Object Format      │ sections, symbols, relocs    │
  │ (link-time check)  │ mismatches = undef ref       │
  ├────────────────────┼──────────────────────────────┤
  │ Load Format        │ segments, ld.so, GOT/PLT     │
  │ (exec-time check)  │ ASLR, RELRO, W^X hardening   │
  ├────────────────────┼──────────────────────────────┤
  │ Introspection      │ DWARF, .eh_frame, symtabs    │
  │ (tooling contract) │ missing = lying profilers    │
  └───────────────────────────────────────────────────┘
```

---

## 3. How It Actually Works

### 3.1 Dependence DAGs, List Scheduling & Phase Ordering

A basic block is a partial order—a Directed Acyclic Graph (DAG) whose edge weights are execution latencies in cycles. Every valid topological order is correct; scheduling minimizes stalls against two hard lower bounds:

```text
  i1:ldr d1  i2:ldr d2      i4:ldr d4  i5:ldr d5
     │4         │4             │4         │4
     └────┬─────┘              └────┬─────┘
          ▼                         ▼
     i3:fmul d3                i6:fmul d6
          │3                        │3
          └────────────┬────────────┘
                       ▼
                  i7:fadd d7 ──(2)──► i8:fadd d0

  CriticalPath  = longest weighted root->leaf (11 cyc)
  ResourceBound = max_p (ops(p) / capacity(p))
  Cycles       >= max(CriticalPath, ResourceBound)
```

Edges arise from three register hazard families plus structural port limits and memory alias dependences (see [05. Loops, Inlining, Alias & Escape Analysis](../02-middle-end-ir-and-optimizations/05-loops-inlining-alias-and-escape-analysis.md)):

- **Read-After-Write (RAW, true):** real data flow; cannot be eliminated.
- **Write-After-Read (WAR, anti) & Write-After-Write (WAW, output):** false naming artifacts from reusing register names. Hardware register renaming in OoO cores deletes WAR/WAW every cycle, whereas static Register Allocation (RA) *manufactures* them before post-RA scheduling runs.

Microarchitectural latency and throughput are separate budgets. Measured on Neoverse-N1: 64-bit `mul Xd` has the same 4-cycle latency as 32-bit `mul Wd` but **3× worse throughput** (3.0 vs 1.0 cyc/op). `fmadd` chained through its accumulator hits a dedicated forwarding bypass (**1.99 cyc** vs 3.98 cyc through the multiplicand).

Worse, memory has no single latency: randomized pointer chasing measures **4.0 cyc** (L1d, 1.4 ns), **16.7 cyc** (L2), **104.5 cyc** (4 MiB), and **340.4 cyc** (128 MiB DRAM, 114.9 ns). A static scheduler picks one constant (usually L1 hit) and is wrong by 85× on every DRAM miss—the core reason EPIC/Itanium lost to OoO hardware. An OoO core overlaps ~6 concurrent 340-cycle DRAM loads (Memory-Level Parallelism (MLP) = 58.9 cyc/load), hiding ~2,000 cycles of latency inside a 160-entry ROB:

```text
  FETCH/DECODE -> RENAME (deletes WAR & WAW hazards!)
                     │
                     ▼
             DISPATCH + ~160-entry ROB
                     │
                     ▼
      OUT-OF-ORDER ISSUE (oldest-ready per port:
        ALU / MUL / FP / Load / Store / Branch)
                     │
                     ▼
      IN-ORDER RETIRE (precise exceptions)
```

Optimal scheduling is NP-complete, so production compilers use `O(V + E)` greedy **List Scheduling**: compute each node's critical-path `height(n) = max_s(lat(n → s) + height(s))` (0 for leaves), sort the `Ready` queue by height (tie-breaking on successors, latency, then loads), and issue into free ports each cycle. Combinatorial ILP schedulers (e.g., Unison) gain only 1–3% at 100–1000× the compile time.

**Worked example (2×-unrolled dot product on an in-order 2-issue core: 1 load pipe, 1 FP pipe, `ldr` 4, `fmul` 3, `fadd` 2):**

```text
  Unscheduled (in-order stalls on i3 before loading i+1):
    i1@0 -> i2@1 -> i3@5 -> i4@6 -> i5@7
    -> i6@11 -> i7@14 -> i8,i9@16 -> i10@17 -> done @18c

  List-scheduled (i4,i5 share height=9 -> hoisted!):
    c0: i1,i9  c1: i2,i10  c2: i4  c3: i5  c5: i3
    c7: i6     c10: i7     c12: i8 -> done @ cycle 14
  Result: 18c -> 14c (1.29x; lower bound = 13c)
```

Forward scheduling can jam the tail; backward jams the head. LLVM's `MachineScheduler` therefore runs **bidirectionally** from both ends.

**The Scheduling vs. RA Phase-Ordering Conflict:**

```text
  SCHEDULE FIRST                 ALLOCATE FIRST
  ──────────────                 ──────────────
  Hoists loads & interleaves     Reuses physical regs
  chains -> long live ranges     aggressively
         │                              │
         ▼                              ▼
  Register pressure spikes       False WAR/WAW edges
  -> allocator inserts spills    pin every instruction
  -> spills wreck schedule       -> scheduler is stuck
```

Doubling Instruction-Level Parallelism (ILP) multiplies live registers. Moving a dot product from 1 to 4 scalar accumulators drops Neoverse-N1 cycles/element from 1.99 to **1.19** (port-bound at 2 loads ÷ 2 pipes = 1.0 floor), but putting 8 accumulators in a stack-spilled array (`double s[8]`) regresses to **2.61 cyc/elem**—2.1× slower than 4 scalars.

Production compilers resolve the dilemma two ways: GCC runs pre-RA `sched1` (disabled on many OoO targets), then RA, then conservative post-RA `sched2`; LLVM's `ScheduleDAGMILive` tracks register-pressure sets dynamically and pivots from latency reduction to pressure reduction whenever a register class hits its limit.

**Global & Loop Scheduling:** Basic blocks average only 5–8 instructions, so compilers cross branches using four strategies:

1. **Trace Scheduling** (Fisher): profile and schedule the hottest CFG path as one block, inserting *compensation code* on off-trace edges (prone to code explosion).
2. **Superblock Scheduling**: tail-duplicate side entries so traces are single-entry/multi-exit (10–30% text growth; HotSpot C2's continuation duplication is the JIT equivalent).
3. **Hyperblock & If-Conversion**: delete unpredictable branches via predication (`csel`/`cmov`). Measured on 4M bytes: on random data, `csel` wins **4.4×** (**9.90 → 2.23 cyc/elem**, implying a **~15.8-cycle** mispredict penalty); on sorted data, `csel` *loses* **11%** (2.00 → 2.23 cyc/elem) by executing both arms unconditionally.
4. **Modulo Scheduling (Software Pipelining)**: overlap loop iterations starting one every Initiation Interval (`II`), bounded by `MII = max(ResMII, RecMII)` where `ResMII = max_r ⌈uses(r) ÷ cap(r)⌉` and `RecMII = max_c ⌈delay(c) ÷ distance(c)⌉`.

```text
  SOFTWARE PIPELINING (II = 2 cycles/iteration)
    c0: A0
    c1: B0  A1
    c2: C0  B1  A2      <-- steady-state kernel runs
    c3: ..  C1  B2  A3      3 iterations overlapped
```

For `a[i] = a[i]*b[i] + 1.5`, 3 memory ops over 2 pipes give `ResMII = 2` (measured: **2.013 cyc/elem**). Modulo scheduling is indispensable on GPUs (`ptxas`, AMDGPU—no ROB) and VLIW DSPs (TI C6000, Hexagon), but buys ~0.25% on OoO CPUs—where conservative RTL aliasing even caused GCC `-fmodulo-sched` to estimate `RecMII = 16` instead of 1.

### 3.2 Peephole Optimization, Superoptimization & Code Layout

Peephole optimization slides a small local window over instructions to clean up rubble left by selection and RA:

- **Idiom & strength rewrites:** `x * 9 → add x0, x0, x0, lsl 3`; x86-64 `xor eax, eax` zeroing (shorter encoding + breaks false dependency in hardware renamer); `lea` multi-term arithmetic without touching flags; `-(a*b) → fnmul`; branchless `x < 0 ? -x : x → cmp; csneg`.
- **Signed division trap:** Signed `x / 8` requires **4 instructions** (add bias `7` for negative inputs since C rounds toward zero, while arithmetic shift rounds toward `-∞`), whereas unsigned `/ 8` is a single `lsr`.
- **Pair formation (`ldp`/`stp`):** GCC's `peephole2` fuses adjacent AArch64 loads/stores. Issue throughput is identical (0.50 cyc/load), but code density doubles—halving L1i fetch and decode pressure at binary scale.
- **Compiler homes:** LLVM `InstCombine` (IR), `DAGCombiner` (SelectionDAG), and `PeepholeOptimizer` / `MachinePeephole` (MachineInstr); GCC `combine` and `peephole2`; Cranelift declarative ISLE rules.

Three correctness bugs haunt hand-written peepholes: (1) silently clobbering condition flags (`NZCV`/`EFLAGS`), (2) folding Undefined Behavior (UB) or poison values (e.g., signed `x + 1 > x`), and (3) floating-point contraction (`a*b+c → fma` rounds once instead of twice; legal under GCC's C default `-ffp-contract=fast`, illegal in strict IEEE-754 and Java unless `Math.fma` is used).

**Superoptimization & Verification:** **STOKE** uses stochastic MCMC search (beating hand-tuned Montgomery multiply); **Souper** queries Satisfiability Modulo Theories (SMT) solvers on LLVM IR slices to discover missing `InstCombine` rules; **Minotaur** searches Single Instruction, Multiple Data (SIMD) shuffle spaces. **Alive2**—an SMT equivalence verifier modeling UB and poison—gates `InstCombine` in LLVM CI and acts as an RL verification oracle for LLM-proposed rewrites.

**Code Layout:** On large server binaries that miss L1i and iTLB constantly, scheduling the *fetch stream* beats instruction scheduling. Pettis-Hansen block ordering places the hot successor at fall-through, hot/cold splitting moves rare paths to `.text.unlikely`, and post-link optimizers rewrite layout from production profiles: Meta's **BOLT** delivers **2–15%** (7% on HHVM over PGO+LTO), while Google's **Propeller** + AutoFDO gains **5–10%** on Linux kernels via incremental block-section relinking.

### 3.3 Calling Conventions, Aggregate Passing & Stack Frames

Every ABI splits registers roughly 50/50 between **caller-saved** (volatile: cheap scratch for leaf functions) and **callee-saved** (non-volatile: survive calls in hot loops):

| Role | System V AMD64 | Windows x64 | ARM64 AAPCS64 |
| :--- | :--- | :--- | :--- |
| Int args | `rdi,rsi,rdx,rcx,r8,r9` | `rcx,rdx,r8,r9` | `x0`–`x7` (8) |
| FP args | `xmm0`–`xmm7` (indep.) | `xmm0`–`xmm3` (pos.) | `v0`–`v7` (8) |
| Return / `sret` | `rax,rdx` / `rdi`→`rax` | `rax` / `rcx`→`rax` | `x0,x1` / `x8` |
| Callee-saved | `rbx,rbp,r12`–`r15` | `+rdi,rsi,xmm6`–`15` | `x19`–`28,v8`–`15`* |

*(AAPCS64 preserves only the low 64 bits of `v8`–`v15`; `x16`/`x17` are linker-veneer scratch. All three enforce **16-byte stack alignment** before a call for SIMD instructions.)*

Four ABI rules drive cross-platform native interop bugs:

1. **Positional vs. independent pools & shadow space:** On System V, `(int, double, int, double)` uses `rdi, xmm0, rsi, xmm1`. On Windows x64, slots are *shared positionally*, using `rcx, xmm1, r8, xmm3` (skipping `rdx, xmm0, r9, xmm2`), and the caller **must** reserve **32 bytes of shadow space** above the return address—even for a 0-argument callee—as spill homes for the first four args.
2. **Aggregate / struct passing:** System V classifies structs ≤ 16 B into two 8-byte "eightbytes" (`INTEGER` beats `SSE`); if not enough registers remain for *all* halves, the entire struct goes to `MEMORY` (never split). Structs > 16 B or non-trivial C++ types use a hidden `sret` pointer in `rdi` (echoed in `rax`). Windows x64 passes only `{1, 2, 4, 8}`-byte structs by value; anything else is copied by the caller and passed by pointer. AAPCS64 adds **Homogeneous Floating-point Aggregates (HFA)**: up to four same-type FP fields pass directly in `d0`–`d3`.

| C Struct | Size | SysV AMD64 | Win64 / ARM64 |
| :--- | :--- | :--- | :--- |
| `{int x,y,z}` | 12 B | 2 int regs | ptr / `x0,x1` |
| `{int i; double d}` | 16 B | `rdi`+`xmm0` | ptr / `x0,x1` |
| `{double a,b,c}` | 24 B | `MEMORY` stack | ptr / `d0`–`d2` (HFA) |

3. **Varargs:** Caller cleans stack args so `printf` works. On System V, `al` holds the count of XMM registers used; the callee checks `test %al, %al` to skip dumping 128 B of `xmm0–7` into its 176 B `reg_save_area` when no floats were passed, and `va_list` is a 24 B struct (`gp_offset`, `fp_offset`, `overflow_arg_area`, `reg_save_area`).
4. **Stack frame & the Red Zone:**

```text
   high addr
  ┌──────────────────────────────────────────┐
  │ overflow args (in decl order, lowest @+8)│
  ├──────────────────────────────────────────┤
  │ return address (pushed by `call`)        │
  ├──────────────────────────────────────────┤ ═ CFA - 8
  │ saved rbp (if frame pointer kept)        │ ◄─ rbp
  │ callee-saved regs + locals/spills + out  │
  ├──────────────────────────────────────────┤ ◄─ rsp
  │ 128-byte RED ZONE (SysV leaves ONLY!)    │
  └──────────────────────────────────────────┘
   low addr
```

System V lets leaf functions use the **128 bytes below `rsp`** without adjusting `rsp`, saving two instructions per leaf call. Kernel code, interrupt handlers, and signal stacks **must** compile with `-mno-red-zone`, or asynchronous interrupts overwrite live locals. Windows x64 has no red zone.

**Frame Pointers vs. DWARF Profiling:** Keeping `rbp` (`-fno-omit-frame-pointer`) costs **< 1%** (1–2% worst case), which is why Fedora 38+ and Ubuntu 24.04 LTS made it the default. Omitting it breaks `perf record --call-graph fp` silently—fabricating false call edges (`__libc_start_main → mid`, dropping `main` and `top`). Switching to `--call-graph dwarf` copies raw stack slabs per sample and recovers exact stacks, but inflates `perf.data` by **31×** (523 KB vs 16.7 KB).

### 3.4 DWARF CFI Unwinding & Zero-Cost C++ Exceptions

When `-O2` inlines helpers and omits frame pointers, `.debug_info` (DWARF 5 default; DWARF 6 draft) maps PCs to source via Debugging Information Entries (`DW_TAG_inlined_subroutine`, `DW_TAG_call_site_parameter`, and `DW_AT_location` stack-machine programs), while `.debug_line` runs a state-machine bytecode explaining non-monotone line stepping.

Runtime unwinding uses **`.eh_frame`**—DWARF Call Frame Information (CFI) loaded into memory (11.6% of `.text` in `git`, 17.7% in `libjvm.so`). A shared Common Information Entry (CIE) plus one Frame Description Entry (FDE) per function encode how to compute the Canonical Frame Address (CFA, caller's `rsp` before `call`) and saved-register offsets at *every* PC, including prologues and epilogues. Windows Portable Executable (PE) binaries instead use sorted `.pdata` `RUNTIME_FUNCTION` records + compact `.xdata` prologue opcodes, avoiding global loader locks.

**Itanium ABI Zero-Cost C++ Exceptions:** Zero instructions run on the happy path; throwing triggers a **two-phase unwind** guided by a personality routine (`__gxx_personality_v0`) reading `.gcc_except_table`'s Language-Specific Data Area (LSDA):

```text
  throw() ─► PHASE 1: SEARCH (read-only!)
               walk frames via .eh_frame FDEs
               ask personality/LSDA: "catch match?"
               (no handler -> std::terminate sees
                intact stack for core dump)
                         │ match found
                         ▼
             PHASE 2: CLEANUP
               re-walk frames to handler
               run destructors / landing pads
               jump to catch block
```

Measured cost on g++: **~2.6 µs fixed + ~620 ns per frame** (3.26 µs at depth 1; 64.5 µs at depth 100; **+40%/throw** across 4 concurrent threads due to `dl_iterate_phdr` contention). HotSpot Java exceptions avoid `.eh_frame`, walking per-nmethod tables in tens of nanoseconds—where `fillInStackTrace` dominates unless stackless or C2's "fast throw" kicks in.

### 3.5 Mangling, PIC, GOT/PLT, Linkers & Native Bridges

Linkers see a flat string-to-address map, so languages mangle types into symbol names. Under the Itanium C++ ABI, `_ZNK4acme6Widget4areaEi` decodes as `_Z` (mangled), `N..E` (nested), `K` (`const`), length-prefixed `4acme`/`6Widget`/`4area`, `i` (`int` arg)—encoding parameters (never return type, explaining why return-type overloading is illegal), with `S_` back-references. `extern "C"` disables mangling for stable C/plugin boundaries; Rust 1.97+ defaults to reversible `v0` mangling; MSVC uses an incompatible scheme (`?area@...`).

**Object Formats, Relocations & Linkers:** Executable and Linkable Format (ELF) files expose link-time *sections* (`.text`, `.rodata`, `.data`, `.bss` taking zero disk bytes, `.rela.*`, `.dynsym`) and load-time *segments* (`PT_LOAD`, `PT_INTERP` naming `ld.so`, `PT_GNU_STACK` non-executable, `PT_GNU_RELRO`). Mach-O replaces flat relocation tables with `LC_DYLD_CHAINED_FIXUPS` (linked lists threaded through data pages) and uses a two-level namespace; PE binds imports to named DLLs.

Relocations are deferred arithmetic (`offset, type, symbol, addend`): `PC32` (`S+A-P`), `PLT32`, `GOTPCREL`, `RELATIVE` (`B+A`), `IRELATIVE` (glibc ifunc CPU dispatch). Linkers (`ld.bfd` → LLVM `lld` → massively parallel `mold`, ~4.9× faster than `lld` at median, and `wild`) also perform **relaxation**: `R_X86_64_REX_GOTPCRELX` rewrites a GOT load into a direct address when a symbol proves local. Meanwhile, **`DT_RELR`** (`-Wl,-z,pack-relative-relocs`) bitmap-packs 192-bit `RELATIVE` entries into ~2 bits each—critical when `libjvm.so` carries 118,688 dynamic relocs (2.84 MB `.rela.dyn`).

**PIC, PIE, ASLR & GOT/PLT:** Position-Independent Code (`-fPIC`) uses RIP-relative addressing (`adrp`+`add` on AArch64) so `.text` stays read-only and shared across processes. Position-Independent Executables (`-fPIE -pie`) let Address Space Layout Randomization (ASLR, 28 bits of mmap entropy on x86-64) randomize the main binary too. Cross-module calls route through the Global Offset Table (GOT) and Procedure Linkage Table (PLT):

```text
  LAZY BINDING (historical)
  call foo@plt -> endbr64; jmp *GOT[n]
    1st call: push idx -> PLT0 -> _dl_runtime_resolve
    (uses r11, GOT[1] link_map, patches GOT[n] = &foo)
    later calls: direct indirect jump through GOT[n]

  FULL RELRO (-Wl,-z,relro,-z,now — modern default)
  ld.so resolves ALL GOT slots at startup, then calls
  mprotect(PROT_READ) via PT_GNU_RELRO -> kills GOT
  overwrite exploits. -fno-plt skips the PLT stub and
  calls *GOT[n] directly (saves ~1.7 ns / ~5 cycles).
```

Intel Control-Flow Enforcement Technology (CET) splits `.plt` and `.plt.sec` so every indirect target lands on `endbr64`. Measuring a cross-Dynamic Shared Object (DSO) PLT call shows **2.71 ns vs 1.01 ns** direct (~5 cycles), but the bigger cost is **semantic interposition**: ELF's flat search order (`LD_PRELOAD` → exe → `DT_NEEDED` BFS → `dlopen`, powering jemalloc/tracers) forces `-fPIC` libraries to route internal calls through the PLT and forbids inlining them—unless compiled with **`-fvisibility=hidden -fno-semantic-interposition`**. Never export mutable globals from `.so` files, or non-PIC executables emit `R_X86_64_COPY` relocations that freeze the variable's size at link time.

**HotSpot JNI vs. Panama FFM:** Crossing from JVM JIT code into native C costs **~7.6 ns (~22 cycles)** on JDK 21 (JNI 10.10 ns vs `dontinline` Java 2.53 ns): switching to the platform ABI, prepending `JNIEnv*` and `jclass`/`jobject` (shifting args by two—omitting them silently passes `JNIEnv*` as arg 0!), flipping `_thread_in_Java → _thread_in_native` with a memory fence, creating a GC handle block, and checking safepoints on return.

**Foreign Function & Memory (FFM)** (`java.lang.foreign`, finalized in JDK 22 JEP 454, with 2× faster native-segment allocation in JDK 25) eliminates C glue by running the platform's ABI classifier in Java over a `FunctionDescriptor`/`StructLayout`, supporting `Linker.Option.critical` (skips state transitions for trivial calls) and `firstVariadicArg(int)` for System V varargs. Looking ahead, ABIs evolve only via backward-compatible volatile state: Intel APX adds 16 caller-saved Extended General-Purpose Registers (EGPRs, `r16–r31`) with new relocations, while Windows ARM64EC runs x64 ABI conventions atop AArch64 instructions.

---

## 4. In Production & Live Inspection

Reach for these commands when diagnosing loop bottlenecks, ABI mismatches, or broken flame graphs:

```bash
# 1. Pipeline bottleneck classification & GCC sched dump
llvm-mca -mcpu=neoverse-n1 -mtriple=aarch64 \
  -iterations=100 -bottleneck-analysis loop.s
# Sample output: Resource Pressure [15.7%] A57UnitL
#                Data Dependencies [39.6%] fmadd d0
gcc -O2 -mcpu=neoverse-n1 -fsched-verbose=5 \
  -fdump-rtl-sched2-details -c hot.c

# 2. Check for register spills inside a hot loop body
objdump -d ./app | sed -n '/<hotfn>:/,/ret/p' \
  | grep -E '\[sp,|%rsp\)'

# 3. Inspect ELF sections, relocations & RELRO/NOW flags
readelf -SW ./app && readelf -r ./app.o
readelf -d ./app | grep -E 'NEEDED|BIND_NOW|RELRO'

# 4. Trace symbol interposition & decode crash addresses
LD_DEBUG=bindings,libs ./app 2>&1 | grep malloc
nm -D --defined-only libfoo.so | c++filt
addr2line -e ./app -f -i -C 0x1198

# 5. Ground truth PMU stalls & truthful unwinds
perf stat -e cycles,instructions,branch-misses ./app
perf record --call-graph fp ./app  # needs -fno-omit-fp
readelf --debug-dump=frames ./app | head -n 40
```

For mixed Java/native flame graphs, pass `-XX:+PreserveFramePointer` to HotSpot (for `perf` and native edges; `async-profiler` walks Java frames natively) and inspect JIT dependence graphs with `-XX:+UnlockDiagnosticVMOptions -XX:+PrintAssembly`.

**Reading `perf stat` back-end signals:**

| PMU Symptom | Binding Bottleneck | Where to Fix |
| :--- | :--- | :--- |
| Low IPC + backend stalls | Latency chain / cache | Break recurrence / prefetch |
| Low IPC + frontend stalls | L1i / iTLB misses | PGO, BOLT, Propeller layout |
| High branch-miss % | Unpredictable branch | Sort data, hoist, or `csel` |
| High IPC (~3+), still slow | Instruction count | Vectorize / middle-end IR |

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Failure Mode / Trap | Root Cause | Concrete Fix |
| :--- | :--- | :--- |
| Fabricated flame graph | Omitted frame pointer (`fp`) | `-fno-omit-frame-pointer` |
| Unrolled loop 2× slower | Accumulators spilled to stack | Check `objdump` for `sp`/`rsp` |
| `.so` won't inline self | ELF semantic interposition | `-fvisibility=hidden` + `-fno-semantic-interposition` |
| Throw spikes p99 latency | `.eh_frame` + `dl_iterate_phdr` | Error codes/`expected` on hot path |

- **Borrowed machine models lie:** Both GCC and `llvm-mca` schedule Neoverse-N1 using Cortex-A57 reservations (`ca57_*`, `A57UnitL`), overstating `fmadd` latency by 350% (9 vs 2 cyc). Trust `llvm-mca`'s *port-vs-dependence classification*, never its absolute cycle count; verify against `perf stat` and sanity-check Performance Monitoring Unit (PMU) counters against wall clock and issue width.
- **Porting micro-optimization folklore across languages fails:** Four accumulators sped up C by 1.7× on Arm N1, yet *regressed* Java C2 by **9%** (2.18 → 2.37 cyc/elem) because C2 already had a 2-cycle forwarded `fmadd` recurrence and struggled to eliminate four sets of array bounds checks.
- **Benchmarking mirages:** glibc's `rand() & 255` uses an additive-feedback recurrence that TAGE branch predictors learn (reporting 2.1% mispredicts instead of ~50%—use `xorshift64`); pure benchmark loops also get hoisted out by the compiler. Always verify achieved Instructions Per Cycle (IPC) does not exceed the core's issue width.
- **When NOT to over-optimize:** Never hand-schedule instruction order for an OoO server CPU—change the *dependence graph* (break recurrences, vectorize, fix aliasing) or *code layout* (PGO, BOLT/Propeller). Reserve `-fmodulo-sched` and aggressive `-mtune` for in-order embedded cores, DSPs, and GPU kernels. Prefer dynamic linking + `DT_RELR` for multi-process fleets needing fast CVE patching; prefer static linking for single-process containers and fast CLI startup (~145 µs saved over `ld.so`).

---

## 6. 60-Second Cheat Sheet

- **Graph beats order on OoO CPUs:** Breaking a dependence chain buys up to 5.8× and code layout buys up to 14.5×, whereas compiler instruction scheduling buys ~0% on OoO cores—yet remains essential on in-order cores, VLIW DSPs, and GPUs.
- **Bounds first:** Compute `CriticalPath` vs `ResourceBound` (or `MII = max(ResMII, RecMII)` for loops) before touching code; `llvm-mca -bottleneck-analysis` tells you whether to break recurrences or widen ports.
- **Phase-ordering conflict:** Scheduling too early inflates live ranges and spills; scheduling too late hits RA-created WAR/WAW edges. Modern compilers use pressure-aware scheduling (LLVM) or pre/post-RA passes (GCC).
- **Peepholes & layout:** `ldp`/`stp` pay in L1i density, not issue cycles; Alive2 verifies UB/poison safety; BOLT/Propeller win 2–15% by scheduling the fetch stream.
- **Know your ABI:** SysV uses 6 int + 8 independent FP regs, ≤ 16 B eightbyte struct packing, and a 128 B leaf red zone (`-mno-red-zone` in kernels); Win64 uses 4 positional slots, 32 B shadow space, and pointers for structs > 8 B; AAPCS64 uses 8 + 8 regs, `x8` `sret`, and HFAs.
- **Keep frame pointers & avoid hot throws:** `-fno-omit-frame-pointer` costs < 1% and prevents fabricated call graphs; C++ exceptions are zero-cost until thrown, then cost ~2.6 µs + 620 ns/frame under lock contention.
- **Modern ELF defaults:** Build PIE + Full RELRO (`-z relro -z now`) + `DT_RELR` for security and fast startup; compile shared libraries with `-fvisibility=hidden -fno-semantic-interposition` to restore inlining; prefer JDK FFM over hand-rolled JNI glue.

← [06. Instruction Selection & Register Allocation](06-instruction-selection-and-register-allocation.md) · [Index](../README.md) · Next: [08. Interpreters, Bytecode VMs & JIT Compilers →](../04-runtimes-jit-and-gc/08-interpreters-bytecode-vms-and-jit-compilers.md)
