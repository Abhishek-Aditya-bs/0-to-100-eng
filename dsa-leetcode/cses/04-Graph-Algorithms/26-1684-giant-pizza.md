# 26. Giant Pizza

> **CSES 1684** · [Task page](https://cses.fi/problemset/task/1684)
> **Difficulty** ★★★★★ · **Pattern** 2-SAT via implication graph + SCC
> **LeetCode cousin** none — pure CP. Satisfiability of Equality
> Equations (LC 990) is the union-find baby version of the same idea
> **Harness** FastIO required

---

## 1. The problem

`n` family members are ordering one pizza with `m` possible toppings.
Each person states exactly two wishes; a wish is either `+ x`
("topping `x` must be on the pizza") or `- x` ("topping `x` must not
be"). Choose the toppings so that **at least one wish of every person**
is satisfied.

**Input.** First line `n` and `m`. Then `n` lines, each holding two
wishes, e.g. `+ 1 + 2`.

**Output.** `m` symbols, `+` for an included topping and `-` for an
excluded one. If no valid pizza exists, print `IMPOSSIBLE`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 10⁵` |
| `x` | `1 ≤ x ≤ m` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
3 5
+ 1 + 2
- 1 + 3
+ 4 - 2

Output
- + + + -
```

That pizza drops topping 1 (person 2 is happy), keeps topping 2
(person 1 is happy) and keeps topping 4 (person 3 is happy). The code
below prints `+ + + + +`, which also satisfies all three people — CSES
judges this task with a checker, so any valid pizza scores.

---

## 2. What is really being asked

**Every person is a two-literal OR clause, and the pizza is a boolean
assignment.** Let `xᵢ` mean "topping `i` is on the pizza". Then `+ 1
+ 2` is `(x₁ ∨ x₂)` and `- 1 + 3` is `(¬x₁ ∨ x₃)`. The question is
whether the conjunction of all `n` clauses is satisfiable, and if so
with what assignment. That is **2-SAT**, verbatim.

**Two literals per clause is the entire reason this is tractable.**
3-SAT is NP-complete; 2-SAT is linear. The dividing line: `(a ∨ b)` is
logically identical to `(¬a ⇒ b) ∧ (¬b ⇒ a)` — if `a` fails, `b` must
carry the clause, and vice versa. So `n` clauses become `2n` directed
edges over `2m` nodes, one node per literal, `xᵢ` and `¬xᵢ` both
present. A three-literal clause has no such rewrite.

**Contradiction is a cycle.** If the graph contains a path `xᵢ ⇝ ¬xᵢ`
*and* a path `¬xᵢ ⇝ xᵢ`, then assuming either value forces its own
negation. Mutual reachability is exactly "same SCC" — so the whole
feasibility question collapses to the previous problem, CSES 1683.

---

## 3. Brute force

**The honest first idea: try every pizza.** Enumerate all subsets of
the `m` toppings, and for each one scan the `n` people to see whether
every person got at least one wish. Stop at the first survivor.

**Cost.** Time `O(2ᵐ · n)`, space `O(m)`.

```
assignments = 2ᵐ
m = 20   ⇒  2²⁰ ≈ 10⁶        × n = 10⁵  ⇒  10¹¹  (already TLE)
m = 40   ⇒  2⁴⁰ ≈ 10¹²
m = 10⁵  ⇒  2¹⁰⁰⁰⁰⁰, a number with about 30 000 digits
```

**Read it as:** exhaustive search over toppings is finished long before
`m` reaches the size of an actual menu, let alone `10⁵`.

- `2ᵐ` — the number of possible pizzas
- `n` — the cost of validating one pizza

**The smarter-looking fallback is still exponential: DPLL.** Guess a
topping, propagate the forced consequences, backtrack on conflict.
That is the real SAT-solver algorithm and it is excellent in practice,
but its worst case is still `O(2ᵐ)` and CSES tests are built to hit
worst cases. For **two**-literal clauses a strictly linear method
exists, so guessing is not needed at all.

---

## 4. Optimal approach

Build one node per literal, two implication edges per person, then run
the SCC machinery from problem 25 and read the answer off the
component ordering.

```
  node numbering (topping t, zero-based i = t − 1)
      2i     = "topping t is IN"
      2i + 1 = "topping t is OUT"
      negate a literal with   v XOR 1

  person "+ 1 + 2"  is  (x1 ∨ x2)  and contributes
      ¬x1 ─► x2          (if 1 is out, 2 must be in)
      ¬x2 ─► x1          (if 2 is out, 1 must be in)

  the sample's six edges
      ¬x1 ─► x2      ¬x2 ─► x1
       x1 ─► x3      ¬x3 ─► ¬x1
      ¬x4 ─► ¬x2      x2 ─► x4

  no SCC holds both xᵢ and ¬xᵢ   ⇒   satisfiable
```

**Read it as:** each literal is a node, each person is the two ways
their clause can be rescued, and a topping is contradictory exactly
when "in" and "out" sit in one mutually-reachable blob.

- `xᵢ` (x-sub-i) — the boolean "topping `i` is on the pizza"
- `¬` — logical negation, one XOR on the node index
- SCC — strongly connected component, as built in problem 25

**Steps.**

1. Read each person's two wishes as literal node ids `a` and `b`.
   Emit edges `a ⊕ 1 → b` and `b ⊕ 1 → a`.
2. Build forward and reverse CSR graphs over the `2m` literal nodes.
3. Run iterative Kosaraju, labelling SCCs `1 … k` in **topological
   order** of the condensation (label 1 is a source).
4. If `comp[2i] == comp[2i+1]` for any topping, print `IMPOSSIBLE`.
5. Otherwise set topping `i` to `+` exactly when
   `comp[2i] > comp[2i+1]`, and print the `m` symbols.

**Invariant.** For every edge `u → v` of the implication graph, the
chosen assignment never makes `u` true while `v` is false — which is
precisely "no implication is violated", hence every clause holds.

**Why the comparison rule works.** Implication edges come in mirrored
pairs: `u → v` exists iff `¬v → ¬u` exists, so the condensation is
skew-symmetric and mirroring reverses topological order. Take any edge
`u → v` with `u` chosen true. If `v` were false then `¬v` was chosen,
so `¬v` is later than `v`; mirroring makes `¬u` earlier than `u` —
which is what `u` true already says. No edge can have a true tail and
a false head, so every clause holds.

**Which way "later" runs depends on your SCC code.** The Kosaraju in
problem 25 numbers sources first, so later means a **larger** label and
the test is `comp[x] > comp[¬x]`. Tarjan numbers sinks first, so the
same rule reads `comp[x] < comp[¬x]`. Write down which convention your
routine uses before you write the comparison; getting it backwards
produces a perfectly formed, completely wrong pizza.

**Why no recursion appears below.** The literal graph has `2m = 2·10⁵`
nodes and a chain of forced implications can be that deep, so a
recursive Tarjan or Kosaraju blows the JVM's `~512 kB` default stack
and CSES reports it as a runtime error. Both passes here are flat
`int[]` loops, so no `1 << 26` thread is needed. Toolkit trap 5.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    // literal node: '+' t -> "t is IN", '-' t -> "t is OUT"
    static int lit(int t, int sign) {
        return sign == '+' ? 2 * (t - 1) : 2 * (t - 1) + 1;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int N = 2 * m, E = 2 * n;
        int[] ea = new int[E], eb = new int[E];
        int[] stF = new int[N + 1], stR = new int[N + 1];
        int ec = 0;
        for (int i = 0; i < n; i++) {
            int s1 = io.nextChar(), t1 = io.nextInt();
            int s2 = io.nextChar(), t2 = io.nextInt();
            int a = lit(t1, s1), b = lit(t2, s2);
            ea[ec] = a ^ 1; eb[ec++] = b;      // not a  =>  b
            ea[ec] = b ^ 1; eb[ec++] = a;      // not b  =>  a
        }
        for (int i = 0; i < E; i++) {
            stF[ea[i] + 1]++;
            stR[eb[i] + 1]++;
        }
        for (int v = 0; v < N; v++) {
            stF[v + 1] += stF[v];
            stR[v + 1] += stR[v];
        }
        int[] toF = new int[E], toR = new int[E];
        int[] pf = Arrays.copyOf(stF, N + 1);
        int[] pr = Arrays.copyOf(stR, N + 1);
        for (int i = 0; i < E; i++) {
            toF[pf[ea[i]]++] = eb[i];
            toR[pr[eb[i]]++] = ea[i];
        }

        // ---- Kosaraju pass 1: finish order, iterative ----
        int[] it = Arrays.copyOf(stF, N);
        int[] stk = new int[N];
        int[] order = new int[N];
        boolean[] vis = new boolean[N];
        int oc = 0;
        for (int s = 0; s < N; s++) {
            if (vis[s]) continue;
            vis[s] = true;
            int top = 0;
            stk[top++] = s;
            while (top > 0) {
                int u = stk[top - 1];
                if (it[u] < stF[u + 1]) {
                    int v = toF[it[u]++];
                    if (!vis[v]) {
                        vis[v] = true;
                        stk[top++] = v;
                    }
                } else {
                    order[oc++] = u;
                    top--;
                }
            }
        }

        // ---- pass 2: labels 1..k in topological order ----
        int[] comp = new int[N];
        int[] q = new int[N];
        int k = 0;
        for (int i = N - 1; i >= 0; i--) {
            int s = order[i];
            if (comp[s] != 0) continue;
            k++;
            int qh = 0, qt = 0;
            comp[s] = k;
            q[qt++] = s;
            while (qh < qt) {
                int u = q[qh++];
                for (int e = stR[u]; e < stR[u + 1]; e++) {
                    int v = toR[e];
                    if (comp[v] == 0) {
                        comp[v] = k;
                        q[qt++] = v;
                    }
                }
            }
        }

        for (int i = 0; i < m; i++) {
            if (comp[2 * i] == comp[2 * i + 1]) {
                io.println("IMPOSSIBLE");   // x forces not-x
                io.flush();
                return;
            }
        }
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < m; i++) {
            // later in topological order wins
            line.append(comp[2 * i] > comp[2 * i + 1] ? '+' : '-');
            if (i + 1 < m) line.append(' ');
        }
        io.println(line);
        io.flush();
    }

    // ---------- harness, 00-Java-Toolkit.md §3 ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        int nextChar() throws IOException {     // reads '+' or '-'
            int c = read();
            while (c <= ' ') c = read();
            return c;
        }

        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max m |
|---|---|---|---|
| Enumerate pizzas | `O(2ᵐ·n)` | `O(m)` | dead past m ≈ 25 |
| DPLL backtracking | `O(2ᵐ)` worst | `O(m)` | adversarial — TLE |
| 2-SAT via SCC | `O(n + m)` | `O(n + m)` | `4·10⁵` — AC |

Nodes `2m = 2·10⁵`, edges `2n = 2·10⁵`. Roughly a dozen `int` arrays
of that length — about 10 MB, well inside 512 MB.

---

## 7. Gotchas

- **`nextInt` would eat the sign.** The toolkit's parser treats a
  leading `-` as a negative number, so calling `nextInt` on `- 1`
  returns `−1` and silently shifts the whole line. Read the sign as a
  raw byte with `nextChar` first. This is the bug that costs people
  twenty minutes on this task.
- **Both mirrored edges, every time.** `(a ∨ b)` needs `¬a → b`
  **and** `¬b → a`. Emitting only one direction still produces a graph
  and still produces an answer — an invalid one, on tests where the
  omitted implication was the binding constraint.
- **Check every topping for `comp[2i] == comp[2i+1]` before printing
  anything.** One contradictory topping makes the whole pizza
  impossible, even if the other `m − 1` look fine.
- **Know your SCC numbering direction.** Kosaraju-as-written labels
  sources first, so `+` is `comp[x] > comp[¬x]`. Tarjan is the
  opposite. A flipped comparison passes the sample often enough to
  fool you and fails the big tests.
- **A topping nobody mentions is free.** Its two nodes are isolated,
  land in different components, and the rule picks one arbitrarily.
  Do not special-case it.
- **`m` symbols on one line, one `StringBuilder`.** `10⁵` `println`
  calls is toolkit trap 2.

---

## 8. Interview angle

- **The probe is the clause-to-implication rewrite.** Say
  "`(a ∨ b)` is `(¬a ⇒ b) ∧ (¬b ⇒ a)`" and the rest follows
  mechanically. Candidates who cannot produce that line are reduced to
  describing backtracking, and the interview ends there.
- **Expect "why is 3-SAT different?"** Because `(a ∨ b ∨ c)` does not
  become an implication between *single* literals — falsifying `a`
  leaves you `(b ∨ c)`, still a choice, not a forced consequence. No
  choice is exactly what makes the graph formulation work.
- **Expect "prove your assignment is consistent."** Use the
  skew-symmetry argument from section 4: edges come in mirrored pairs,
  mirroring reverses topological order, so picking the later component
  of each pair can never leave an implication with a true tail and a
  false head.
- **Transfers to** scheduling with conflicting pairs, register
  allocation with two-colour constraints, feature-flag consistency
  checks, and LC 990 — which is the same "contradiction is a cycle"
  instinct with equality instead of implication.
