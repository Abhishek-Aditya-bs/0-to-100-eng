← [Compilers & Runtimes](../README.md) · Next: [02. Type Systems & Type Inference →](02-type-systems-and-type-inference.md)

# 01. Lexing, Parsing & ASTs

> **A compiler front end is a loss-controlled compression pipeline: bytes become tokens (regular), tokens become trees (context-free), and trees gain bindings and flow proofs (semantic).** Getting the theory right is the easy 20%; error recovery, cache-friendly tree layout, and millisecond editor incrementality are the engineering 80%.

---

## 1. The Engineering Problem

Skipping clean front-end boundaries causes four recurring production failures:

- **Character-level grammars collapse.** A 400-rule grammar over raw characters needs ~1,500 optional whitespace slots, inflates parse tables, runs 10–100× slower, and emits useless diagnostics (`unexpected 'n'`, not `unexpected identifier 'nt'`).
- **Silent precedence and conflict bugs.** Hand-rolled expression loops mis-parse `a || b && c` as `(a || b) && c`; ignoring a single Bison shift/reduce conflict lets a default shift silently alter SQL semantics.
- **Lossy trees break tooling.** Dropping comments and whitespace makes formatters, autofix linters, and codemods produce unreviewable diffs.
- **Pointer-chasing and throw-on-error break editors.** In a Language Server Protocol (LSP) editor, code is syntactically broken on *every keystroke*, and a 60 Hz frame leaves only ~1–4 ms to re-parse.

The front end changes the alphabet at every layer, collapsing a 5 MB preprocessed C++ translation unit by ~25× in symbol count:

| Layer | Alphabet | Symbols (5 MB) | Machine |
|---|---|---|---|
| Raw bytes | 256 | 5,000,000 | File I/O |
| Unicode scalars | ~1.1 M | ~5,000,000 | UTF-8 decoder |
| Tokens | ~120 | ~700,000 | Finite automaton |
| AST nodes | ~200 | ~200,000 | Pushdown / stack |

Lexing runs at 2–10 cycles/byte instead of pushing 5 M characters through a 20–200 cycles/char parser.

---

## 2. The Mental Model in One Picture

```text
  SOURCE BYTES (UTF-8)
     │  decode + record line_starts[]
     ▼
  ┌───────────────────────────────────────────────────┐
  │ 1. LEXER (Combined DFA + Maximal Munch)           │
  │    Token = (kind, span(lo, hi), payload)          │
  │    Drops trivia (batch) or keeps trivia (IDE)     │
  └────────────────────────┬──────────────────────────┘
                           ▼
  ┌───────────────────────────────────────────────────┐
  │ 2. PARSER (RD + Pratt, or LR/GLR/PEG)             │
  │    Always returns (Tree, Diagnostics) — no throw  │
  └───────────┬──────────────────────────┬────────────┘
              ▼                          ▼
  ┌───────────────────────┐  ┌────────────────────────┐
  │ Lossless CST          │  │ Meaning-shaped AST     │
  │ (Red-Green, trivia)   │  │ (SoA u32 index arena)  │
  │ Formatters, LSP, fix  │  │ Compilers, typecheck   │
  └───────────────────────┘  └───────────┬────────────┘
                                         ▼
  ┌───────────────────────────────────────────────────┐
  │ 3. SEMANTIC ANALYSIS (Pre-Desugaring!)            │
  │    Symbol tables → Name resolution → Flow proofs  │
  │    (Definite assignment, reachability, match)     │
  │    Poisoned symbols + ERROR type kill cascades    │
  └────────────────────────┬──────────────────────────┘
                           ▼
  Hygienic Desugaring → Core Language / HIR / IR
```

---

## 3. How It Actually Works

### 3.1 Lexical Analysis: Automata, Maximal Munch & Scanner Speed

Tokens do not nest, so **regular languages** suffice—and regular languages are closed under complement with decidable equivalence, letting generators detect overlapping rules mechanically. Every regex-based lexer follows a three-theorem pipeline: **Kleene** (regex = NFA = DFA), **Rabin–Scott** (subset construction), and **Myhill–Nerode** (unique minimal DFA).

**1. Thompson's Construction (Regex → NFA):** Each regex operator builds a Nondeterministic Finite Automaton (NFA) fragment with *one* entry and *one* exit using ε-transitions (`≤ 2m` states for an `m`-node regex, linear, zero blow-up).

**2. Subset Construction (NFA → DFA):** Each reachable ε-closed cloud of NFA states becomes one Deterministic Finite Automaton (DFA) state.

**3. Hopcroft's Minimization:** Partition states into `{non-accepting, accepting}` and split blocks whenever a symbol maps members to different blocks, queueing only the **smaller half** to achieve `O(n · k · log n)`. (Brzozowski's 2-line alternative—`det(rev(det(rev(A))))`—is often faster on small token DFAs despite exponential worst case.)

Worked end-to-end on `a(b|c)*`:

```text
  Thompson NFA (10 states, start=1, accept={10}):
    1 -a-> 2 -e-> 9 -e-> 7 -e-> 3 -b-> 4 -e-> 8 -e-> 10
                  |      └-e-> 5 -c-> 6 -e-┘  |
                  └---------e---------> 10    └-e-> 7

  Subset DFA (4 live states; dead ⊥ omitted):
    A={1} -a-> B={2,9,7,10,3,5}* -b-> C={4,8,7,10,3,5}*
                  | c   ┌--b--┘  c       ^  |
                  v     v        |       b  c
                D={6,8,7,10,3,5}*--------┘  └-┘

  Hopcroft Minimal DFA (B,C,D share signature → merge):
    ┌───┐  a   ╔═════╗
    │ A │─────►║ BCD ║◄─┐ b, c
    └───┘      ╚═════╝──┘
```

The `2^n` subset blow-up is real: `(a|b)*a(a|b)^k` has `k + 2` NFA states but `2^(k+1)` minimal DFA states (2 M states at `k = 20`). Real token sets stay local; Flex trailing context (`r/s`) is the usual accidental trigger.

**Maximal Munch & Tie-Breaking:** At offset `i`, pick the **longest** matching rule; break length ties by **declaration order** (keywords before identifiers); if nothing matches, emit a 1-byte `ERROR` token so the lexer always makes progress. The scanner keeps a `last_rule` / `last_end` ledger and **rolls back** on hitting the dead state:

```text
  Input: 1..10   Rules: INT [0-9]+, FLOAT [0-9]+'.'[0-9]+
  j=0 '1' -> accept INT  (last_end=1)
  j=1 '.' -> S_dotseen   (not accepting)
  j=2 '.' -> DEAD        -> emit INT("1"), rewind to j=1
```

**Where Pure DFAs & Maximal Munch Break (Lexer Hacks):**
- **Nested block comments** (`/* /* */ */`, Rust/Swift/Kotlin) match `O^n C^n`, which is non-regular; solve with a DFA plus an integer depth counter (one-counter automaton).
- **Interpolated strings & layout** (Python PEP 701 f-strings, `INDENT`/`DEDENT` stacks, Rust `r#"..."#`) use a bounded **mode/width stack** inside the scanner.
- **C `typedef` ambiguity:** `(a)*b` is a cast or multiplication depending on whether `a` is a typedef, forcing C's classic "lexer hack" (consulting the symbol table while lexing).
- **C++/Java `>>` closers:** Maximal munch lexes `List<List<int>>` as shift `>>`; C++11 and `javac` fix this *in the parser* by splitting `>>` when closing type arguments.
- **Go semicolon insertion:** The lexer injects `;` at newlines following identifiers, literals, `return`, `)`, `]`, or `}`.
- **Keywords & contextual keywords:** Never add 250 DFA keyword states. Lex one `[A-Za-z_][A-Za-z0-9_]*` rule, hash the raw zero-copy byte slice directly (V8 uses `gperf` on length + first 2 bytes; `rustc` pre-interns keywords at contiguous low `SymbolId`s), and leave contextual keywords (`var`, `async`, `sealed`) as plain identifiers for the parser.

**Scanner Speed, Token Layout & Spans:** Table-driven DFAs (`tbl[s][eq[c]]`) funnel every transition through *one* indirect branch, causing 15–20 cycle mispredictions. Direct-coded scanners (`re2c`, hand-written `switch`/`goto`) give each state its own biased branch site and run **1.5–3× faster**.

On an Apple M1 (100 KB source): naive hand-written ~10.0 cyc/B (320 MB/s), Logos DFA ~5.6 cyc/B (573 MB/s), tuned hand-written with register-width keyword hashing + Single Instruction, Multiple Data (SIMD) whitespace/identifier classification (NEON `TBL` / x86 `PSHUFB`) ~3.8 cyc/B (844 MB/s), with `simdjson` structural scanning as the ~1.2 cyc/B ceiling. GCC's `libcpp` uses one SSSE3 `PSHUFB` instruction to scan `\r`, `\n`, `\`, and `?` simultaneously via distinct mod-16 values, while V8 pairs a 128-entry ASCII flag table with bulk `AdvanceUntil` scanning.

Store tokens in a Struct of Arrays (SoA) (`tags: [u8]`, `starts: [u32]` = **5 B/token** in Zig, recomputing `end` lazily instead of 16 B/token padded structs). Store spans as 8-byte `(lo: u32, hi: u32)` byte offsets—Clang packs file + macro into a single 32-bit `SourceLocation`; `rustc` packs 8-byte `Span` with an interner spill—and derive line/column lazily via `O(log L)` binary search on `line_starts[]`.

### 3.2 Top-Down Parsing & Pratt Binding Powers

A **Context-Free Grammar (CFG)** `G = (N, T, P, S)` adds a stack to handle nesting. A grammar is **ambiguous** if one string has two parse trees—e.g., `E → E + E | E * E | id` on `1 + 2 * 3` (yields 7 or 9), or the **dangling `else`** (`if a then if b then x else y`, universally bound to the nearest `if`). Ambiguity is undecidable in general; generators only detect decidable *conflicts*.

**Recursive Descent (RD) & LL(1):** One function per nonterminal produces a **leftmost derivation** top-down. Immediate left recursion (`E → E + T | T`) causes infinite recursion before consuming a token; eliminate it by rewriting `A → β A'`, `A' → α A' | ε` (or writing a `while` loop that folds `lhs` left-associatively) and **left-factor** shared prefixes (`S → if E then S S'`).

An **LL(1)** predictive table maps `(Nonterminal, Lookahead)` using two least-fixed-point sets:
- `FIRST(α)`: terminals that can start `α` (plus `ε` if `α` can vanish). Drives dispatch and `"expected one of ..."` errors.
- `FOLLOW(A)`: terminals that can appear immediately after `A` (plus end-of-input `⊣`). Places `ε`-rules in LL(1) tables, reductions in SLR, and panic-mode sync sets.

Few real languages are pure LL(1) (even left-factored dangling `else` puts both `else S` and `ε` in `M[S', else]`), so hand-written RD resolves conflicts explicitly in code.

**Pratt Parsing (Top-Down Operator Precedence):** A classic RD precedence cascade burns 15 stack frames just to parse the literal `1`. Vaughan Pratt's algorithm collapses all expression precedence into **one loop** driven by a `(lbp, rbp)` binding-power table:
- `lbp < rbp` → **left-associative** (left op grips tighter)
- `lbp > rbp` → **right-associative** (right op grips tighter)
- `lbp == rbp` → **non-associative** (`a < b < c` fails)

```text
  Op            lbp  rbp  Assoc     Rule
  ────────────  ───  ───  ────────  ──────────────────
  = +=            2    1  right     expr(min_bp):
  + -            13   14  left        lhs = prefix()
  * /            15   16  left        loop:
  ^ (power)      18   17  right         op = peek()
  unary - !       -   17  prefix        if lbp <= min:
  call ( . [     21    -  postfix         break
                                        next()
                                        rhs = expr(rbp)
                                        lhs = Bin(op,l,r)
```

Worked trace on `1 + 2 * 3 ^ 2 ^ 1 - 4`:

```text
  call       lhs   peek  check        action
  ─────────  ────  ────  ───────────  ────────────────
  expr(0)    1     +     13 > 0  ✓    recurse expr(14)
   expr(14)  2     *     15 > 14 ✓    recurse expr(16)
    expr(16) 3     ^     18 > 16 ✓    recurse expr(17)
     expr(17) 2    ^     18 > 17 ✓    recurse expr(17)
      expr(17) 1   -     13 ≤ 17 ✗    return 1
     lhs = (2 ^ 1) -     13 ≤ 17 ✗    return (2^1)
    lhs = 3^(2^1)  -     13 ≤ 16 ✗    return (3^(2^1))
   lhs = 2*(3^...) -     13 ≤ 14 ✗    return (2*(...))
  lhs = 1+(2*...)  -     13 > 0  ✓    expr(14) -> 4
  Result: ((1 + (2 * (3 ^ (2 ^ 1)))) - 4), max depth 5
```

Every major hand-written front end (`rustc`, Go, Clang, `javac`'s `term2Rest`, V8) uses **RD for statements/declarations + Pratt for expressions**.

### 3.3 Bottom-Up Parsing, PEGs & Incremental Recovery

Bottom-up **Shift-Reduce** parsers trace a **rightmost derivation in reverse**: *shift* tokens onto a stack until the top forms a **handle** (complete right-hand side), then *reduce* to its nonterminal. Because they commit *after* seeing a rule's body, left recursion is natural and strictly more grammars are accepted.

An **LR(0) state** is the `CLOSURE` of dotted items (`A → α · β`), linked by `GOTO(I, X)`. The LR hierarchy differs strictly in how lookaheads narrow reductions:

- **SLR(1):** Uses global `FOLLOW(A)`. Breaks on C lvalue/rvalue assignment (`S → L = R | R`, `L → * R | id`, `R → L`): because `=` can follow an `R` inside `*R = ...`, `=` enters global `FOLLOW(R)`, causing a false **shift/reduce conflict** at state `I2`:

```text
  State I2 = GOTO(I0, L) on C "*p = q" grammar:
    SLR(1):   S -> L · = R  (shift '=')
              R -> L ·      (reduce on FOLLOW(R) ∋ '=')
              ▲ FALSE shift/reduce conflict on '='!

    LR(1):   [S -> L · = R , ⊣]  (shift '=')
             [R -> L ·     , ⊣]  (reduce ONLY on ⊣)
              ▲ Disjoint lookaheads -> NO conflict
```

- **Canonical LR(1):** Attaches exact lookahead per item (`[R → L ·, ⊣]`), eliminating the conflict, at the cost of 10–100× larger state tables.
- **LALR(1):** Merges LR(1) states sharing identical LR(0) cores, keeping LR(0)'s tiny state count while preserving per-state lookaheads. Merging never creates shift/reduce conflicts, *can* create **reduce/reduce conflicts** (e.g., `S → a A d | b B d | a B e | b A e`, `A → c`, `B → c` merges `[A → c·, d/e]` with `[B → c·, d/e]`). Ships in Bison, Yacc, and SQLite's **Lemon** (reentrant push parser with keyword fallback).
- **IELR(1) & Pager LR(1):** Near-LALR size with full LR(1) power; Bison (`%define lr.type ielr`) and Menhir (CompCert).
- **GLR & Earley:** **Generalized LR (GLR)** (Tomita 1985; Bison `%glr-parser`, Tree-sitter) forks stacks at conflicts to parse *all* CFGs into a parse forest (`O(n³)` worst case). **Earley** parses all CFGs via a dynamic-programming chart (`O(n³)` general, `O(n²)` unambiguous, `O(n)` LR-like) with 10–100× higher constants.

**PEG, Packrat & ALL(*):** **Parsing Expression Grammars (PEGs)** replace unordered `|` with **ordered choice** `/` and add zero-width `&e`/`!e` predicates. Ambiguity vanishes by construction, but silent dead code appears (`'a' / 'ab'` never matches `'ab'`).

**Packrat** memoizes `memo[rule][pos]` for `O(n · |rules|)` time and memory; **CPython** (PEP 617) uses selective memoization + Warth's seed-`FAIL` left-recursion growth and emits the AST directly. **ANTLR 4** uses **ALL(*)**, running dynamic Augmented Transition Network (ATN) simulation at parse time and caching DFA edges (`O(n⁴)` worst case, mitigated via two-stage `SLL → LL` parsing).

**Error Recovery & Incremental Parsing:**
- **Panic-mode sync:** Skip tokens until reaching `FOLLOW(construct) ∪ ancestor_closing_delimiters` (so a stray `{` never eats the file), and **assert forward progress** (`posAfter > posBefore`) to prevent infinite loops. Suppress cascades via error caps (`clang -ferror-limit=20`, `javac -Xmaxerrs=100`) and a 1–3 token quiet window.
- **Resilient LL (rust-analyzer, Roslyn):** Never throw; emit a flat `Open/Advance/Close` event stream that builds a complete tree containing explicit `ERROR` and zero-width `MISSING` nodes.
- **Incremental reuse:** **Tree-sitter** edits byte offsets and reuses an old subtree iff (a) it is outside the edited range, (b) the current LR parser state matches its original state, (c) it has no `ERROR`/`MISSING` nodes, and (d) no lookahead changed—cutting edits to microseconds. **rust-analyzer** takes the complementary path: fast full-file resilient parse + lazy function-body lowering under **Salsa** demand-driven memoized queries, because parsing is ~1.5 ms while name resolution (25 ms) and type inference (55 ms) dominate LSP latency.

### 3.4 Syntax Trees: Red-Green CSTs & Data-Oriented SoA ASTs

A **Concrete Syntax Tree (CST)** preserves every punctuation mark, comment, and byte of whitespace so `print(parse(text)) == text` holds byte-for-byte. An **Abstract Syntax Tree (AST)** discards parentheses and unit productions because the tree shape already encodes precedence.

**Red-Green Lossless Trees (Roslyn, `rowan`/rust-analyzer, `swift-syntax`):**

```text
  GREEN LAYER (persistent)      RED LAYER (lazy façade)
  ────────────────────────      ───────────────────────
  Immutable, no parent ptr      Built top-down on query
  Stores WIDTH only (shared)    Has parent + abs offset
  ┌──────────────────┐          ┌─────────────────────┐
  │ BinaryExpr  w=9  │◄──green──│ BinaryExpr  @off=14 │
  │ ├ Ident     w=1  │          │ parent: Stmt        │
  │ ├ Trivia    w=1  │          └─────────────────────┘
  │ ├ '+'       w=1  │   One green node is reused at
  │ └ Ident     w=1  │   many offsets across edits!
  └──────────────────┘
```

**Trivia attachment rule:** Trailing trivia owns everything on the same line through `\n`; leading trivia owns everything from the previous `\n`. Deleting or moving a declaration therefore keeps its inline and header comments intact.

**Data-Oriented AST Layout (SoA Arenas vs Pointer Trees):** On 64-bit HotSpot (compressed oops), a single OOP binary AST node costs **32 bytes** (12 B header + `pos` + 4 refs; JDK 27 JEP 534 compact headers trim the header to 8 B). **Zig's** `MultiArrayList` **Struct of Arrays (SoA)** arena stores `u32` indices with zero padding: `tags: [u8]` (1 B) + `main_token: [u32]` (4 B) + `lhs: [u32]` (4 B) + `rhs: [u32]` (4 B) = **13 bytes/node**.

| Layout (80k nodes) | Total RAM | B/node | Tag-only scan |
|---|---|---|---|
| JVM OOP pointers | 2.56 MB | 32 B | 2.56 MB (2/line) |
| Tagged union AoS | 1.28 MB | 16 B | 1.28 MB (4/line) |
| SoA `u32` arena | 1.04 MB | 13 B | **80 KB (64/line)** |

Because most passes skip non-matching node kinds, streaming a 1-byte `tags` array touches **32× fewer cache lines** (64 tags vs 2 JVM nodes per 64-byte line), buying **>30% faster** type checking and IR generation in Zig, plus O(1) arena deallocation and `memcpy` serialization. Carbon, Oxc, and SWC use the same arena-index design.

**Annotations & Traversal:** Batch compilers (`javac`) mutate inline fields (`node.sym`, `node.type`); IDEs keep the tree immutable and store annotations in **side tables** (Roslyn `SemanticModel`, Salsa queries). For Wadler's `N × M` expression problem, **sealed types + exhaustive `switch`** beat the OOP Visitor pattern (adding a node kind breaks the build loudly), while flat `for (i..N)` loops over SoA `tags[]` eliminate virtual dispatch entirely.

### 3.5 Symbol Tables, Flow Proofs & Hygienic Desugaring

**Lexical Scoping & Symbol Tables:** Resolving a name walks enclosing scopes (`block → method → class → file → package`), first hit wins—which implements shadowing automatically. Two designs dominate:
- **Chain of hash maps:** `O(depth)` lookup (typically ~6 levels; use small-vector ≤ 8 entries before promoting to a map). Scopes are first-class storable values—required for IDE autocomplete.
- **Single hash map + undo log:** `O(1)` lookup for batch compilers. On `declare(n, s)`, push `(n, old_binding)` onto `undo`; on `exitScope()`, pop back to the scope mark and **restore** displaced bindings (never delete):

```text
  int x = 1;            names={x:L1}   undo=[]
  {                     enter          mark=0
    int x = 2;          names={x:L2}   undo=[(x, L1)]
    use(x);             -> resolves L2 (shadowing)
  }                     exit -> pop    names={x:L1}
  use(x);               -> resolves L1 restored!
```

**Two-Pass Resolution, Hoisting & Scope Graphs:** Locals use sequential scope, while class/module members (and JS/Python hoisted declarations) use whole-scope semantics so mutual recursion works. Collect all declarations in **Pass 1** before resolving bodies in **Pass 2**.

For large codebases, use **lazy completers** (`javac` `Symbol.completer`, IntelliJ binary **stub trees**: a few KB vs multi-MB ASTs) and guard cyclic inheritance with **three-colour DFS** (`WHITE/GREY/BLACK`). Languages like Java separate namespaces (`Package/Type/Expr/Method/Label`) and run 3-phase overload resolution (strict subtyping → +boxing → +varargs; `list.remove(1)` binds `remove(int)`, not `remove(Object)`).

For cross-file imports and re-exports, **Scope Graphs** model resolution as regex-constrained graph paths (`P* · I? · D`), and **GitHub Stack Graphs** make them file-incremental. (Reference Attribute Grammars like JastAdd/ExtendJ achieve similar demand-driven memoization declaratively, though cyclic attribute debugging is harder than explicit passes.)

**Pre-Desugaring Semantic & Flow Proofs:**
- **Definite Assignment (DA):** Track two bit-vectors (`inits` and `uninits`) merged with bitwise **AND** at join points, plus `DA-when-true`/`DA-when-false` for short-circuit `&&`/`||`:
```text
  x=1;                      inits(x,y,z) = 1 0 0
  if (c) { y=2; }           then: 1 1 0
  else   { y=3; z=4; }      else: 1 1 1
  merge: 110 & 111 = 1 1 0  -> use(y) OK, use(z) ERROR
```
- **Reachability:** Track "can complete normally" bottom-up. Java rejects `while (false) { S }` as unreachable but explicitly permits `if (false) { S }` for `#ifdef`-style conditional compilation.
- **Exhaustiveness:** Maranget's **usefulness matrix** (`rustc_pattern_analysis`) checks if wildcard `_` is still useful against pattern rows—finding both redundant arms and missing counterexamples (NP-complete worst case, linear on real code). Java 21 sealed switches emit a synthetic `MatchException` trap for separate-compilation safety.
- **Const Folding & Capture Preliminaries:** Folding `static final` primitives/Strings inlines them into caller constant pools (a silent stale-value hazard on partial rebuilds). Java's `Flow.CaptureAnalyzer` enforces effectively-final lambda captures; Rust defers full borrow/lifetime checking to MIR after lowering.

**Hygienic Late Desugaring & Cascade Suppression:** Desugaring reduces ~60 surface forms (`for-each`, `try-with-resources`, `?`, `async`) into ~12 core forms, shrinking every downstream pass 3× (`rustc`: `AST → HIR → THIR → MIR`; `javac`: `PARSE → ENTER → ATTR → FLOW → TRANSTYPES → LOWER → GENERATE`).

Always run `ATTR` and `FLOW` **before** desugaring so errors name user syntax; copy source spans onto synthetic nodes; generate hygienic names (`i$0`) that user code cannot capture. On any unresolved name, bind a **poisoned symbol** carrying a universal `ERROR` type that suppresses downstream diagnostics—cutting 31 cascading errors down to **1**.

---

## 4. In Production & Live Inspection

| System | Lexer / Parser | Tree & Semantics |
|---|---|---|
| **Clang** | Hand-written RD + Pratt | Pointer AST, 32-bit `SourceLocation` |
| **rustc** | Hand-written RD + Pratt | Typed arenas, `AST→HIR→THIR→MIR` |
| **javac** | Hand-written RD + `term2Rest` | Mutable AST, inline slots, `Flow` |
| **Zig** | Hand-written SoA tokenizer | 13 B/node `MultiArrayList` SoA AST |
| **Roslyn** | Hand-written + `QuickScanner` | Red-Green CST + lazy `SemanticModel` |
| **rust-analyzer** | Resilient LL event stream | `rowan` Red-Green CST + Salsa queries |
| **CPython** | Hand-written mode stack | Selective Packrat PEG → direct AST |
| **Tree-sitter** | Generated GLR | Persistent incremental CST |

**Live Inspection & Profiling Commands:**

```bash
# Inspect exact lexer munch & token spans
clang -cc1 -dump-tokens foo.c
python3 -m tokenize -e foo.py

# Dump front-end AST, HIR, and lowered bytecode
clang -Xclang -ast-dump -fsyntax-only foo.c
rustc +nightly -Z unpretty=ast-tree main.rs
rustc +nightly -Z unpretty=hir-tree main.rs
javac -Xprint -XDverboseCompilePolicy Foo.java
javap -c -p Foo.class

# Diagnose parser conflicts & DFA table blow-up
bison -Wcounterexamples -Werror=conflicts-sr gram.y
flex -v scan.l
tree-sitter parse --debug file.rs | grep ERROR

# Check if a lexer is branch-bound or L1-bound
perf stat -e instructions,cycles,branch-misses,\
  L1-dcache-load-misses ./mylexer big.src
```

On `perf stat`, a healthy direct-coded scanner runs at 2–6 instructions/byte; `>5%` branch misses points to a table-driven indirect branch, and high L1 misses points to uncompressed DFA tables (`flex -Ce` shrinks 256 columns to ~35 equivalence classes, cutting a 100 KB L2 table to ~14 KB in L1).

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **Hand-written vs. generated:** Use generators (`re2c`, Bison/IELR, Menhir, ANTLR 4) for large, stable, spec-driven grammars (SQL dialects, DSLs, protocols)—and enforce zero conflicts in CI (`%expect 0`, `menhir --compare-errors`). Hand-write RD + Pratt when error quality, context sensitivity, and IDE incrementality dominate (GCC dropped Bison for hand-written RD in 3.4–4.1 for these exact reasons).
- **Unicode & security hazards:** Never use a backtracking regex engine (`java.util.regex`) for lexing—one pathological literal triggers exponential ReDoS. Pin your Unicode UAX #31 (`XID_Start`/`XID_Continue`) version and NFC/NFKC policy, reject unterminated Trojan Source bidi overrides (CVE-2021-42574) and homoglyphs (CVE-2021-42694), and never rewrite escapes before lexing (Java's `\u000A` inside a comment terminates the comment and executes trailing code).
- **The LSP column trap:** UTF-8 bytes, UTF-16 code units (LSP mandatory default), and Unicode scalars diverge after the first multi-byte character (`"héllo"` at `l`: byte 4 vs UTF-16 unit 3)—the #1 cause of misaligned editor squiggles.
- **Stack overflows on untrusted input:** Deeply nested expressions or minified JSON blow a 1 MB JVM/OS stack at ~400–5,000 frames. Always enforce an explicit nesting-depth counter returning a diagnostic instead of crashing.
- **When NOT to optimize lexing/parsing:** In a `clang -O2` build, lexing is only **0.2–1%** of total time (the optimizer dominates). Optimize lexing and parsing when they sit on the **interactive latency path** (LSP keystrokes: 20–50% lexing; formatters/linters: 40–90%; bundlers: 30–60%) or when SoA layout speeds up every downstream semantic pass.

---

## 6. 60-Second Cheat Sheet

- **Lexer contract:** Combined DFA (Thompson → Subset → Hopcroft) + maximal munch rollback + `(lo: u32, hi: u32)` byte spans; handle nesting/interpolation with a counter or mode stack, never backtracking regexes.
- **Direct-coded beats table-driven 1.5–3×** because per-state branches let the CPU branch predictor specialize instead of mispredicting one shared indirect jump.
- **Hand-written RD + Pratt** is the production sweet spot: statements read like the spec, while a 12-line `(lbp, rbp)` table encodes every precedence and associativity without 15-frame cascades.
- **LR hierarchy:** SLR uses global `FOLLOW` (false conflicts); LALR merges LR(1) cores (tiny tables, rare R/R conflicts); IELR/Pager recover full LR(1); GLR forks for all CFGs.
- **Two trees, one pipeline:** Keep a persistent **Red-Green CST** (immutable width-only green nodes + lazy red façade) for IDEs/formatters, and a **13 B/node SoA `u32` arena AST** for cache-hot compiler passes.
- **Semantics before sugar:** Run two-pass resolution (undo-log `O(1)` or Scope Graphs), definite assignment (`inits`/`uninits` AND-merge), reachability, and Maranget exhaustiveness *before* hygienic desugaring.
- **Never throw, never cascade:** Always return `(tree, diagnostics)` with `ERROR`/`MISSING` syntax nodes, poisoned symbols, and a universal `ERROR` type that turns 31 errors into 1.

← [Compilers & Runtimes](../README.md) · Next: [02. Type Systems & Type Inference →](02-type-systems-and-type-inference.md)
