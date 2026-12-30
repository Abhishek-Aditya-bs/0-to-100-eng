# Compilers & Runtimes (Late 2026)

← [0-to-100-eng](../README.md)

10 crisp, diagram-first chapters taking you from lexing, parsing, and Hindley-Milner type inference through Static Single Assignment (SSA), dataflow & loop optimizations, instruction selection, graph-coloring register allocation, Application Binary Interfaces (ABIs), tiered Just-In-Time (JIT) compilers, Generational ZGC/Shenandoah, object models, and WebAssembly (**LLVM 22**, **MLIR**, **JDK 25–27 / Project Leyden**, **V8 Maglev + Turboshaft**, **WASI 0.3 & WasmGC**).

```text
  ┌───────────────────────────────────────────────────┐
  │ 04. Runtimes, JIT, GC & Wasm       (Ch 08-10)     │
  ├───────────────────────────────────────────────────┤
  │ 03. Back-End & Code Generation     (Ch 06-07)     │
  ├───────────────────────────────────────────────────┤
  │ 02. Middle-End IR & Optimizations  (Ch 03-05)     │
  ├───────────────────────────────────────────────────┤
  │ 01. Front-End & Type Systems       (Ch 01-02)     │
  └───────────────────────────────────────────────────┘
```

| Goal | Reading Path |
| :--- | :--- |
| Full Mastery | `01` → `10` |
| JVM / V8 Runtime Performance | `03` → `05` → `08` → `09` → `10` |
| LLVM & Native Systems Codegen | `03` → `04` → `05` → `06` → `07` |
| Language & Compiler Builder | `01` → `02` → `03` → `06` → `10` |

---

### 01. Front-End & Type Systems
- [01. Lexing, Parsing & Abstract Syntax Trees](01-frontend-and-types/01-lexing-parsing-and-asts.md)
- [02. Type Systems & Type Inference](01-frontend-and-types/02-type-systems-and-type-inference.md)

### 02. Middle-End IR & Optimizations
- [03. Intermediate Representations & SSA Form](02-middle-end-ir-and-optimizations/03-intermediate-representations-and-ssa.md)
- [04. Dataflow Analysis & Classic Optimizations](02-middle-end-ir-and-optimizations/04-dataflow-analysis-and-classic-optimizations.md)
- [05. Loops, Inlining, Alias & Escape Analysis](02-middle-end-ir-and-optimizations/05-loops-inlining-alias-and-escape-analysis.md)

### 03. Back-End & Code Generation
- [06. Instruction Selection & Register Allocation](03-backend-and-codegen/06-instruction-selection-and-register-allocation.md)
- [07. Instruction Scheduling, Peephole & ABIs](03-backend-and-codegen/07-instruction-scheduling-peephole-and-abis.md)

### 04. Runtimes, JIT, GC & WebAssembly
- [08. Interpreters, Bytecode VMs & JIT Compilers](04-runtimes-jit-and-gc/08-interpreters-bytecode-vms-and-jit-compilers.md)
- [09. Garbage Collection & Modern JVM Collectors](04-runtimes-jit-and-gc/09-garbage-collection-and-modern-jvm-gcs.md)
- [10. Object Models, WebAssembly & Compiler Practice](04-runtimes-jit-and-gc/10-object-models-webassembly-and-compiler-practice.md)
