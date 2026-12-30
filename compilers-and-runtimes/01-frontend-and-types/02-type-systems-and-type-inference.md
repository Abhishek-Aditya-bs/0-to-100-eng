← [01. Lexing, Parsing & ASTs](01-lexing-parsing-and-asts.md) · [Index](../README.md) · Next: [03. IR & SSA Form →](../02-middle-end-ir-and-optimizations/03-intermediate-representations-and-ssa.md)

# 02. Type Systems & Type Inference

> **A type system is a tractable, syntactic proof of the absence of certain errors across every possible execution — deliberately incomplete by Rice's theorem. Type inference turns that checker into a constraint solver using unification and bidirectional flow, trading global polymorphism for fast, modular builds with local errors.**

## 1. The Engineering Problem

Name resolution tells the compiler *which* declaration an identifier refers to; type checking answers *whether the operation is legal for every input, forever*. Four routine production incidents are all the same missing compile-time proof:

1. **The castless `ClassCastException`:** `String id = ids.get(0);` crashes because a `Long` entered an erased `List<String>` via a raw `List` four services earlier. The stack trace blames the reader, never the writer.
2. **The clean-compiling `ArrayStoreException`:** `Object[] buf = new String[1]; buf[0] = 42;` passes `javac` and dies at runtime because Java arrays are unsoundly covariant, forcing a runtime check on every reference array store.
3. **The surprise Null Pointer Exception (NPE):** `order.customer().address().postcode()` fails on 0.3% of orders because `null` inhabits every Java reference type (`null : ∀T. T`), leaving the compiler unable to express non-nullability.
4. **The silent enum extension:** Adding `REFUNDED` to `PaymentState` slips into a `switch` statement's `default:` branch and books refunds as revenue.

Static and dynamic typing differ primarily in **what they quantify over**. A static check proves a claim over the infinite set of all executions at build time, enabling unboxed memory layouts and direct dispatch. A dynamic check inspects one concrete value's runtime tag on one executed path.

Meanwhile, "strong vs. weak" collapses four independent axes: memory safety (C reads bytes at any type), type safety (defined exception vs. Undefined Behavior (UB)), implicit coercion (JavaScript), and escape hatches (TypeScript `any`, Java raw types, Rust `unsafe`). Python is dynamically checked yet type-safe (`"a" + 1` raises); TypeScript is statically checked yet erases everything at runtime.

Without type inference, static types impose an **annotation tax** that causes engineers to opt out. Before Java 7's diamond operator, repeating `Map<String, List<Map<String, Integer>>>` drove teams to raw `Map`s — destroying the proof. Conversely, unchecked global inference leaks across API boundaries: adding `.toSet()` to an unannotated public Kotlin function silently changes its inferred return type from `List<String>` to `Set<String>`, breaking downstream Application Binary Interface (ABI) compatibility.

## 2. The Mental Model in One Picture

Because Rice's theorem (1953) proves every non-trivial semantic property of programs undecidable, a terminating type checker must approximate. Sound systems reject some safe programs (**incompleteness**) so they never accept broken ones (**unsoundness**).

```text
  ALL SYNTACTICALLY VALID PROGRAMS
  ┌────────────────────────────────────────────────────┐
  │  Safe programs (never commit modeled error)        │
  │  ┌──────────────────────────────────────────────┐  │
  │  │  ┌────────────────────────────────────────┐  │  │
  │  │  │ Well-typed (accepted by checker)       │  │  │
  │  │  └────────────────────────────────────────┘  │  │
  │  │       ▲ GAP = Incompleteness (Rice's thm)    │  │
  │  └───────┼──────────────────────────────────────┘  │
  │  Broken  └── Hole crossing out = UNSOUNDNESS       │
  └────────────────────────────────────────────────────┘

  CHECKER (compare knowns)     INFERENCE (solve unknowns)
  ────────────────────────     ──────────────────────────
  f : int → bool, x : int      f : t0, x : t1, res : t2
            │                             │
            ▼                             ▼
    compare int == int?        emit: t0 = (t1 → t2)
            │                             │
            ▼                             ▼
         yes → bool            Unifier → {t0 := t1 → t2}
```

Type soundness is proved via two lemmas (Wright & Felleisen, 1994): **Progress** (a well-typed expression is either a value or can take an evaluation step `e → e'`) and **Preservation** (if `⊢ e : τ` and `e → e'`, then `⊢ e' : τ`). Together, well-typed programs never get *stuck* ("well-typed programs cannot go wrong", Milner 1978). Out-of-bounds exceptions are defined behavior, not stuck states, so they sit outside the theorem.

The Java Virtual Machine (JVM) runs **two** independent checkers: `javac` checks source generics, then the bytecode verifier re-checks `.class` files in one linear pass using `StackMapTable` proof witnesses — proof-carrying code in production that turns `javac` soundness holes into caught exceptions rather than memory corruption.

## 3. How It Actually Works

### 3.1 Typing Judgments, Subtyping & Algebraic Data Types

Type systems are specified as inference rules over judgments `Γ ⊢ e : τ` ("in typing environment `Γ`, expression `e` has type `τ`"). Reading syntax-directed rules bottom-up gives you the recursive `check(env, expr)` tree walk directly:

```text
   x : τ ∈ Γ                 Γ, x : τ1 ⊢ e : τ2
  ─────────── (T-Var)     ──────────────────────── (T-Abs)
   Γ ⊢ x : τ               Γ ⊢ (λx:τ1. e) : τ1→τ2

  Γ ⊢ e1 : τ1→τ2   Γ ⊢ e2 : τ1        Γ ⊢ e : S   S <: T
  ─────────────────────────────(T-App) ──────────────────
          Γ ⊢ e1 e2 : τ2                  Γ ⊢ e : T (Sub)
```

Notice `T-Sub` (Liskov substitutability) is not syntax-directed — it can fire anywhere. Real checkers restore linear-time determinism by restricting subsumption to fixed assignability sites (arguments, assignments, returns).

- **Nominal vs. Structural Subtyping:** In nominal systems (Java, C#, Kotlin, Rust traits), `S <: T` holds only when declared; HotSpot checks class subtyping in `O(1)` via a fixed-depth `_primary_supers` display array (falling back to a secondary-supers scan for interfaces), requiring adapter wrappers for third-party types. In structural systems (TypeScript, Go interfaces, OCaml), `S <: T` holds whenever `S` has the required shape. Go caches method tables (`itab`) per `(type, interface)` pair; TypeScript decides recursive structural types via **coinduction** (tracking an in-flight assumption stack and returning true on cycle re-entry).
- **Polymorphism Taxonomy:** Languages combine three distinct flavors:

| Kind | Mechanism | Dispatch / Cost | Example |
| :--- | :--- | :--- | :--- |
| Parametric | `∀a. a → a` generics | Static or erased | Rust, Haskell, Java |
| Ad-hoc | Traits / Typeclasses | Dict or static mono | Rust `Trait`, Haskell |
| Subtype | `S <: T` Liskov sub. | vtable / `itable` | Java, TypeScript, Go |

Pure parametric polymorphism yields **parametricity** ("theorems for free", Wadler 1989): `<T> List<T> f(List<T>)` cannot fabricate elements — every output element came from the input. Java leaks parametricity via `null`, reflection, `getClass()`, and unchecked casts; safe Rust preserves it.

- **Algebraic Data Types (ADTs) & Exhaustiveness:** Types obey cardinality arithmetic: Product types (records/structs) multiply (`|A × B| = |A| × |B|`), Sum types (tagged unions / Rust `enum` / Java `sealed interface`) add (`|A + B| = |A| + |B|`), functions exponentiate (`|A → B| = |B|^|A|`), `|Unit| = 1`, and `|Void/Nothing| = 0`. "Make illegal states unrepresentable" is cardinality reduction — replacing a 64-state class with a 3-variant sum type.

Compilers check exhaustiveness via **Maranget's pattern-matrix usefulness algorithm**: a match `P` is exhaustive iff the all-wildcard row is useless (`¬useful(P, (_, …, _))`), and row `i` is redundant iff it is useless against rows `1..i-1`. In Java 21+, `sealed` hierarchies + `record` patterns + `switch` expressions enforce build-time exhaustiveness — provided you omit `default:` (guarded `when` cases do not count, and separate recompilation adding a subtype throws `MatchException` at runtime):

```java
sealed interface Shape permits Circle, Rect {}
record Circle(double r)          implements Shape {}
record Rect(double w, double h)  implements Shape {}

double area(Shape s) {
  return switch (s) {            // NO default:
    case Circle(double r)     -> Math.PI * r * r;
    case Rect(double w, double h) -> w * h;
  };
}
```

### 3.2 Variance, Generics Compilation & Ownership / Effects

Variance is derived directly from the **function subtyping rule** (`S-Fun`). A function `S1 → S2` can stand in for `T1 → T2` only if it accepts *wider* inputs (`T1 <: S1`, **contravariant**) and returns *narrower* outputs (`S2 <: T2`, **covariant**). Any type parameter `T` appearing in both positions — like a mutable container with `get()` and `add(T)` — **must be invariant**.

```text
  Position of T          Variance        Rule
  ─────────────────────  ──────────────  ─────────────────
  Output / return only   Covariant       S<:T ⇒ F<S><:F<T>
  Input / param only     Contravariant   S<:T ⇒ F<T><:F<S>
  Both read & write      Invariant       no subtype rel.
  DOM method shortcut    Bivariant       both (TS methods)

  List<? extends Number>        List<? super Integer>
  ┌────────────────────┐        ┌────────────────────┐
  │ get() → Number   ✓ │        │ get() → Object     │
  │ add(anything)    ✗ │        │ add(Integer)     ✓ │
  │ "PRODUCER" (out)   │        │ "CONSUMER" (in)    │
  └────────────────────┘        └────────────────────┘
```

Java 1.0 made arrays covariant (`String[] <: Object[]`) so `Arrays.sort(Object[])` worked before generics existed, paying for that soundness hole with a runtime check on every `aastore` bytecode instruction (`ArrayStoreException`). Java generics chose invariance and added **use-site wildcards** — Bloch's **Producer Extends, Consumer Super (PECS)** rule — plus the private generic capture-helper idiom when you must name `?`. Kotlin (`in`/`out`), C# (`in`/`out`), and Scala (`-`/`+`) use **declaration-site variance**, checked once on the interface declaration. Meanwhile, Java's F-bounded generics (`<T extends Comparable<T>>`) plus contravariant supertypes make Java subtype checking **Turing complete** (Grigore, POPL 2017), and wildcard-bound gaps enabled Amin & Tate's (OOPSLA 2016) 11-line cast-free `ClassCastException` proof.

When compiling generics, runtimes choose among four distinct strategies:

| Strategy | Languages | Runtime Cost | Trade-Off |
| :--- | :--- | :--- | :--- |
| Type Erasure | Java, Kotlin | Boxing + `checkcast` | 1 class; migration compat |
| Monomorphization | Rust, C++ | Zero dispatch, flat | Binary bloat, i-cache miss |
| GC-Shape Stencil | Go | Dict indirection | Moderate code size, flat |
| Reified Generics | .NET CLR | Share refs; JIT vals | `typeof(T)`, flat `Span<T>` |

Erasure's memory bill is concrete on 64-bit HotSpot with compressed ordinary object pointers (oops):

```text
  int[1_000_000]  ──►  4 B × 1M  ≈  4.0 MB (contiguous)

  ArrayList<Integer>(1_000_000)
    backing Object[] : 4 B/ref   ≈  4.0 MB
    1M Integer boxes : 16 B each ≈ 16.0 MB (8-byte align)
    ───────────────────────────────────────
    Total ≈ 20.0 MB (5×) + pointer chase per element
```

Even with 8-byte compact object headers (JDK 25–27), `8 B header + 4 B int = 12 B` still rounds up to **16 B** under 8-byte alignment. Erasure also synthesizes **bridge methods** (carrying hidden `checkcast` instructions) for covariant overrides and bans `new T[]`. Project Valhalla value classes (JEP 401) aim to flatten boxes inline. Conversely, Rust monomorphizes every concrete type ahead of time and provides `dyn Trait` fat pointers (data + vtable) to opt back into erasure; Go stencils one body per garbage-collector pointer shape plus a runtime type dictionary.

Modern type systems extend beyond value shapes into **resources, effects, and gradual boundaries**:
- **Affine & Linear Types:** Linear types require using a value *exactly* once; **affine types** require *at most* once. Rust's ownership and borrow checker is an affine type system enforcing aliasing XOR mutability (`&T` shared OR `&mut T` exclusive), making data-race freedom in safe code a compile-time theorem. Non-Lexical Lifetimes (NLL) end borrows at last use rather than lexical block end; the next-generation **Polonius** checker uses location-insensitive dataflow to accept safe conditional-return patterns NLL rejects.
- **Effect Systems:** Koka and OCaml 5 track side effects (`IO`, `Async`, `Exn`) in function types (`A → B ! E`), generalizing Java's checked exceptions with effect polymorphism and resumable algebraic handlers.
- **Gradual Typing & Null Safety:** Siek & Taha (2006) add a dynamic type `?` (`any`) using **non-transitive consistency** (`int ~ ?` and `? ~ bool`, but `int ≁ bool`). Enforcing soundness at mixed boundaries via runtime contracts hit **88×–104× slowdowns** in Typed Racket (Takikawa, POPL 2016), so industry shipped **erased gradual typing** (TypeScript, Python/Mypy/Pyrefly/ty, Java raw types). For nullability, Kotlin/Swift/C# separate `T` from `T?` with flow-sensitive smart casts (using unsound platform types `String!` at the Java boundary), while Java standardizes on **JSpecify 1.0** (`@NullMarked` + `TYPE_USE` `@Nullable`) enforced by **NullAway** (~1.15× build overhead).

```text
  Kotlin nullability lattice:
              Any?             (top: everything + null)
             /    \
          Any      String?
           │      /      \
        String ──┘     Nothing?  (inhabited ONLY by null)
           \              │
            └───────── Nothing   (bottom: uninhabited)
```

### 3.3 Hindley-Milner Inference, Unification & Value Restriction

**Hindley-Milner (HM)** type inference (Milner 1978, Damas & Milner 1982) computes the unique **principal (most general) type** of every expression with zero annotations via two-level (rank-1 / prenex) stratification:

```text
  Monotypes (τ)  ::= a | int | τ1 → τ2 | C τ1…τn
  Schemes   (σ)  ::= ∀a1…an. τ     (∀ strictly outermost)

  Environment Γ:
    id : ∀a. a → a   (let-bound)   ──► inst fresh per use
    x  : t7          (lambda-bound)──► shared monotype
```

The engine is **Robinson's Unification** (1965): find the **Most General Unifier (`mgu`)** substitution `S` such that `S(t1) = S(t2)` syntactically. Three invariants are mandatory:
1. In the arrow case `(t1a → t1b) ~ (t2a → t2b)`, solve `S1 = unify(t1a, t2a)` and **apply `S1`** before unifying `S1(t1b)` with `S1(t2b)` — omitting `S1` lets `(a → a) ~ (int → bool)` unsoundly pass.
2. Compose substitutions idempotently via `(S2 ∘ S1)(t) = S2(S1(t))` to prevent `O(n²)` chains and stale type variables in diagnostics.
3. Run the **Occurs Check** (`a ∉ ftv(t)`) before binding `a := t`, rejecting infinite cyclic types like `\x. x x` (`t0 ~ t0 → t1`).

Production compilers (GHC, OCaml, `rustc`, `javac`) replace persistent maps with mutable type-variable cells using **Union-Find with path compression** — `O(n · α(n))` near-linear time (Huet 1976) — backed by an undo **trail** (write-ahead log) to roll back speculative overload probes.

**Worked Unification Trace** for `map len (cons "a" nil)` given `map : ∀a b. (a→b) → list a → list b`, `cons : ∀a. a → list a → list a`, `nil : ∀a. list a`, `len : string → int`:

```text
  1. inst map  ⇒ (t0 → t1) → list t0 → list t1
     inst len  ⇒ string → int        (fresh res t2)
     unify (t0→t1)→list t0→list t1 ~ (string→int)→t2
       t0 := string,  t1 := int
       t2 := list string → list int

  2. inst cons ⇒ t3 → list t3 → list t3
     apply "a" ⇒ t3 := string, res: list str → list str
     inst nil  ⇒ list t5
     unify list string ~ list t5     ⇒ t5 := string
     arg type  ⇒ list string

  3. apply (map len) to (cons "a" nil), fresh res t7:
     unify list string → list int ~ list string → t7
       t7 := list int   ⇒ RESULT: list int
```

**Let-Polymorphism** allows `let id = \x. x in (id 1, id "a")` while rejecting `(\id. (id 1, id "a")) (\x. x)`:
- **Instantiation (`inst`):** replaces every `∀`-bound variable with a fresh variable at each use site (`t8` for `id 1`, `t11` for `id "a"`). Lambda parameters stay monotypes and cannot freshen.
- **Generalization (`gen(Γ, τ)`):** quantifies `∀(ftv(τ) \ ftv(Γ)). τ` — subtracting free variables of `Γ` so outer lambda variables are never over-generalized. Production compilers replace scanning `Γ` with **Rémy's levels**: tag each variable with its `let`-nesting depth `L`, generalize only vars with `level > L`, and propagate `min(a.level, b.level)` on union.

**The Value Restriction (Wright, 1995):** Naive HM is **memory-unsound** with mutable references. If `let r = ref []` generalized to `∀a. ref (list a)`, one heap cell could accept `r := [1]` (at `a := int`) and be read via `print_string (head !r)` (at `a := string`). The fix: **generalize a `let` only when its right-hand side is a syntactic value** (variable, literal, lambda, constructor of values), never an application. OCaml displays ungeneralizable vars as weak variables (`'_weak1 list ref`) fixed on first use; Garrigue's relaxed rule still generalizes covariant-only variables.

Modern compilers also replace Algorithm W's interleaved traversal with **Constraint Generation + Solving** (`HM(X)`, GHC `OutsideIn(X)`, `rustc`): pass 1 emits equality, trait, subtype, and region constraints without solving; pass 2 solves them in any order for minimal error spans, pluggable domains, and incremental IDE re-checking.

### 3.4 Bidirectional Type Checking & Where Pure HM Breaks

Every feature modern ecosystems demand breaks an HM assumption:

| Feature | HM Property Broken | Practical Recovery |
| :--- | :--- | :--- |
| Subtyping (`≤`) | No unique `mgu` | Local / bidirectional |
| Records (`r.name`) | Cannot express shape | Row poly `{l:a \| ρ}` |
| Rank ≥ 3 / System F | Undecidable (Wells '99) | Mandatory annotation |
| Poly. recursion | Undecidable (semi-unif) | Mandatory signature |
| Mutable refs | Memory soundness | Value restriction |

With subtyping, an application emits an **inequality** `τ3 ≤ τ1` rather than equality `τ3 = τ1`, leaving infinitely many incomparable solutions. (Algebraic subtyping like **MLsub** restores principal types structurally via output unions `⊔` and input intersections `⊓`, but yields unreadable types that clash with nominal OO lattices.) Even GHC disables local `let`-generalization under `GADTs`/`TypeFamilies` (`MonoLocalBinds`) because abstracting over local constraints hurts usability.

Mainstream languages (Rust, TypeScript, Scala, Kotlin, Java, Swift) instead adopt **Bidirectional Type Checking** (Pierce & Turner 2000; Dunfield & Krishnaswami 2021), splitting typing into two modes:
- **Synthesize (`Γ ⊢ e ⇒ τ`, bottom-up):** compute `τ` from elimination forms (variables, calls, field access).
- **Check (`Γ ⊢ e ⇐ τ`, top-down):** push an expected `τ` inward into introduction forms (lambdas, literals, diamond `<>`).

```text
  List<String> xs = list.stream()
      .map(s -> s.trim())
      .collect(Collectors.toList());

  Declared List<String>  ──(CHECK ⇐ flows DOWN)──┐
                                                 ▼
  .collect(toList()) : R ⇐ List<String> ⇒ R:=List<String>
                                                 │
  .map(s -> s.trim())  ◄─ target Function<String,String>
       │
       └─ s : String (pushed IN), s.trim() ⇒ String (UP)
```

This directly explains Java's three inference tools: diamond `<>` and lambda target typing run in **checking mode (`⇐`, inward)**, while `var` runs in **synthesis mode (`⇒`, outward)**. Combining them (`var l = new ArrayList<>()`) starves both sides and silently degrades to `ArrayList<Object>`; `var f = (a, b) -> ...` and `var x = null` are compile errors by design:

```text
  List<String> a = new ArrayList<>();   // ⇐ inward OK
  var b          = new ArrayList<String>(); // ⇒ out OK
  var c          = new ArrayList<>();   // ArrayList<Obj>
```

Under the hood, `javac` (JLS Ch. 18) runs a four-stage subtype solver across three overload phases (`BASIC` → `BOX` → `VARARITY`):

```text
  1. Bound Set     : L ≤ α (args), α ≤ U (target), α = T
  2. Reduction     : lower formulas (subtyping, throws)
  3. Incorporation : L ≤ α ∧ α ≤ U ⇒ L ≤ U (cap 10,000)
  4. Resolution    : Tarjan SCC cycles → solve leaves
```

Keeping **explicit function signatures** across all these languages is an architectural boundary: every function type-checks independently, enabling parallel/incremental IDE checking, stable ABIs, and `O(1)` error blast radius.

### 3.5 Complexity Cliffs in Practice

HM typability is theoretically **DEXPTIME-complete** (Kfoury et al. / Mairson, 1990): chaining `n` doubling `let`s (`f0 = \x. pair x x; f1 = \x. f0 (f0 x); …`) creates a type of size `2^(2^n + 1) + 1` — `n = 4` hits **131,073 nodes (~2.3 s)** and `n = 5` exceeds **8.6 × 10⁹ nodes**. In real code, HM stays linear because `let`-nesting depth is shallow (3–8) and compilers share internal nodes in hash-consed Directed Acyclic Graphs (DAGs).

Real production build timeouts come from **non-HM extensions**:
- **Swift:** expression-level overload disjunctions (17 overloads of `+`, 9 string-literal protocols) trigger Cartesian search; ~6 disjunctions in one expression trip `"expression was too complex to be solved in reasonable time"`.
- **TypeScript:** recursive conditional/mapped types and coinductive structural graphs blow up memo keys, hitting `ts2589: Type instantiation is excessively deep` (depth cap 100).
- **Java:** 3-phase overload resolution multiplied by deep fluent builder chains or nominal least-upper-bound intersections (`INT#1` from `var r = pick(1, "s")`).

## 4. In Production & Live Inspection

Type checking and inference consume **40–70% of total front-end compile time** — far more than lexing (5–15%) or parsing (10–20%). Consequently, the industry rewrote major checkers in native systems languages:

| Checker / Compiler | Impl. Lang | Inference & Perf Profile |
| :--- | :--- | :--- |
| TypeScript 7.0 | Go | Structural; VS Code 125.7s→10.6s |
| Pyrefly 1.0 / `ty` | Rust | pandas ~1.5–1.9s vs Pyright 144s |
| `rustc` (Rust) | Rust | Fn-local HM + traits + NLL/Polon. |
| `javac` + NullAway | Java | JLS Ch.18 + JSpecify (1.15× time) |

Python typing-spec conformance sits around **98%** for Pyrefly and Pyright vs. **~58%** for Mypy — crucial context before picking a CI gate. Empirically, Gao, Bird & Barr (ICSE 2017) found static types catch **~15% of committed JavaScript bugs**: high ROI for a keystroke-speed check, not a replacement for tests.

**Live Inspection & Debugging Commands:**

```bash
# Java: fail fast on erasure lies & inspect bytecode casts
javac -Xlint:all -Werror Foo.java
javap -c IntBox          # inspect aastore & bridge casts

# Java: narrate deferred inference & dump solver DOT graph
javac -XDdebug.verboseResolution=deferred-inference \
      -XDdebug.dumpInferenceGraphsTo=graphs Foo.java
```

```java
// Java: trap heap pollution AT THE WRITE, not the read
List<String> safe = Collections.checkedList(
    new ArrayList<>(), String.class);
```

```bash
# TypeScript: reveal inferred types & profile slow files
tsc --declaration --emitDeclarationOnly --outDir dts f.ts
tsc --noEmit --noErrorTruncation --extendedDiagnostics
tsc --generateTrace tracedir   # view in chrome://tracing

# Rust / OCaml / Haskell: interrogate the inferencer
RUSTC_LOG=rustc_infer=debug cargo build
ocamlc -i mod.ml               # prints principal / '_weak
# Rust: let x: () = expr;      # GHC: use typed hole `_`
```

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Every mainstream language is **soundy** (Livshits et al., 2015) — sound *except* for a published hole list (Java arrays/raw types/wildcard bounds, TypeScript `any` and bivariant methods, Kotlin `String!` platform types, C# erased nullability). Know your language's holes and triage failures systematically:

| Symptom | Root Cause | First Move |
| :--- | :--- | :--- |
| Castless `ClassCastEx` | Erased heap pollution | Wrap in `checkedList` |
| `ArrayStoreException` | Covariant Java array | Check `getComponentType()` |
| `Occurs check: a~a→b` | Wrong arg count/order | Check arity; not Y-comb |
| `var x = new List<>()` | Synth meets check | Add type arg on RHS |
| `'_weak1` in OCaml | Value restriction | Eta-expand (`fun x -> …`) |
| `ts2589` / Swift hang | Recursive / overload | Split expr; add type annot |

**Building your own inferencer? Five bugs you will write first** (4 of 5 are silent soundness bugs): (1) forgetting `S1` on arrow return types in `unify`, (2) non-idempotent substitution composition, (3) generalizing against stale `Γ` instead of `S1(Γ)`, (4) forgetting `min(level)` in Union-Find `union`, and (5) generalizing non-value expressions (violating the value restriction).

**When NOT to over-optimize types:** Types prove shallow properties over *all* inputs (`∀`); tests prove deep business invariants over concrete inputs. Reaching for Turing-complete type-level gymnastics (deeply nested TypeScript conditional types, 3-level Java F-bounded builders, or dependent-type proofs outside kernels/crypto like seL4, CompCert, and HACL*) trades away compile speed, readable errors, and team velocity. Annotate public signatures, model finite states with flat ADTs, ban raw types and `default:` on sealed switches, and verify complex value invariants with tests.

## 6. 60-Second Cheat Sheet

- **Soundness = Progress + Preservation:** well-typed programs never get stuck. Rice's theorem forces incompleteness — every terminating checker rejects some safe code.
- **Derive variance from `S-Fun`:** functions are contravariant in inputs (`in`) and covariant in outputs (`out`); mutable containers use both and must be invariant (Java's covariant arrays pay runtime `aastore` checks).
- **Generics compilation trade-off:** Erasure keeps binaries small and preserves binary migration at the cost of boxing (`5×` RAM for `ArrayList<Integer>`) and `checkcast`; Monomorphization gives flat, zero-cost code with binary bloat; Go stencils by GC shape; .NET CLR shares ref code and JIT-specializes value types.
- **ADTs & Exhaustiveness:** Product = `×`, Sum = `+`. Use sealed hierarchies/enums without `default:` so adding a variant becomes a compiler-enforced checklist.
- **Hindley-Milner = Unification + `let`-generalization:** Robinson's `mgu` (via Union-Find + undo trail) with the occurs check computes unique principal types; the value restriction prevents mutable-ref unsoundness.
- **Bidirectional Typing scales to real languages:** push expected types down (`⇐`) into lambdas and literals, pull synthesized types up (`⇒`) from calls, and enforce explicit annotations at function signatures.
- **Real inference cliffs are practical, not theoretical:** HM's DEXPTIME bound rarely fires, while Swift overload disjunctions, TypeScript recursive mapped types, and Java 3-phase generic chains routinely stall builds — insert explicit type annotations to split the solver's search.

← [01. Lexing, Parsing & ASTs](01-lexing-parsing-and-asts.md) · [Index](../README.md) · Next: [03. IR & SSA Form →](../02-middle-end-ir-and-optimizations/03-intermediate-representations-and-ssa.md)
