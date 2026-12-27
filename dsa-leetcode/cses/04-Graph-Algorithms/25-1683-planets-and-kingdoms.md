# 25. Planets and Kingdoms

> **CSES 1683** · [Task page](https://cses.fi/problemset/task/1683)
> **Difficulty** ★★★★☆ · **Pattern** Kosaraju SCC, two iterative passes
> **LeetCode cousin** none — pure CP. Critical Connections (LC 1192) is
> the undirected sibling: Tarjan's other output, bridges instead of SCCs
> **Harness** FastIO required

---

## 1. The problem

A galaxy has `n` planets and `m` one-way teleporters. Two planets
belong to the same *kingdom* exactly when there is a route from `a` to
`b` **and** a route from `b` to `a`. Determine the kingdoms.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a teleporter
from planet `a` to planet `b`.

**Output.** First the number of kingdoms `k`. Then `n` integers: the
kingdom label (in `1 … k`) of each planet.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
5 6
1 2
2 3
3 1
3 4
4 5
5 4

Output
2
1 1 1 2 2
```

Planets `1 → 2 → 3 → 1` form a cycle, so all three reach each other.
Planets `4 ⇄ 5` form a second. Planet `3` reaches `4` but `4` never
gets back, so the two groups stay separate.

---

## 2. What is really being asked

**"Mutually reachable" is an equivalence relation, and its classes are
the strongly connected components.** Reflexive (a planet reaches
itself), symmetric by construction, and transitive because you can
concatenate routes. So the kingdoms are a genuine partition — no
planet is in two — and the task is: compute the SCCs of a digraph.

**Any labelling is accepted, only the grouping matters.** CSES judges
this with a checker. You never have to produce the sample's exact
numbers; you have to produce numbers that induce the same partition.
That removes all pressure to sort or canonicalise anything.

**The condensation is the object behind the answer.** Collapse each
SCC to a single node and the result is always a DAG — if two collapsed
nodes reached each other they would have been one SCC. Almost every
follow-up on this problem (Coin Collector, Giant Pizza, both next in
this folder) is really a question about that DAG.

---

## 3. Brute force

**The honest first idea: test the definition pairwise.** For every
planet `a`, BFS from `a` in `G` to get everything it reaches, and BFS
from `a` in `Gᴿ` to get everything that reaches it. The intersection is
`a`'s kingdom. Union-find those together, or just relabel.

**Cost.** Time `O(n · (n + m))`, space `O(n + m)`.

```
per planet = 2(n + m) = 2 × 3·10⁵ = 6·10⁵ ops
n planets  = 10⁵ × 6·10⁵ = 6 × 10¹⁰ ops
Java does ~10⁸ simple ops/s  ⇒  ~600 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** each planet's kingdom is cheap to compute alone, but
computing it once per planet redoes the same traversals `n` times.

- `n + m` — cost of one BFS over the galaxy
- the factor `2` — once forward, once on the reversed graph

**The transitive-closure variant is worse, not better.** Floyd-Warshall
on reachability is `O(n³) = 10¹⁵`, and the bitset `n²/64` memory alone
is `10¹⁰/64` bytes. Reachability closure is the wrong tool whenever
`n` is past a few thousand.

---

## 4. Optimal approach

Kosaraju: one pass to order the planets by DFS finish time, one pass
over the reversed graph in the opposite order. Each flood in the
second pass is exactly one kingdom.

```
  G          1 ──► 2 ──► 3 ──► 4 ──► 5
             ▲           │     ▲     │
             └───────────┘     └─────┘

  pass 1 — iterative DFS on G, append planet when it finishes
      order (earliest finisher first):   5  4  3  2  1

  pass 2 — walk order backwards, flood G reversed
      take 1 : reverse-reach = {1, 3, 2}   ─► kingdom 1
      take 4 : reverse-reach = {4, 5}      ─► kingdom 2
      (2, 3, 5 already labelled, skipped)

  condensation             ┌───────┐     ┌─────┐
  (always a DAG)           │ 1 2 3 │ ──► │ 4 5 │
                           └───────┘     └─────┘
```

**Read it as:** the planet that finishes last sits in a *source* group
of the condensation, so flooding backwards from it cannot leak out of
its own group — it collects that group exactly and nothing else.

- `order[]` — planets in increasing DFS finish time from pass 1
- `Gᴿ` — every teleporter reversed
- `comp[v]` — the kingdom label of `v`, `0` while unassigned

**Steps.**

1. Read the edges once, counting out-degrees and in-degrees, then
   prefix-sum into two CSR graphs: `toF` for `G`, `toR` for `Gᴿ`.
2. Pass 1: iterative DFS over every unvisited planet, appending each
   planet to `order[]` at the moment its edge list is exhausted.
3. Pass 2: walk `order[]` from the back. For each planet with
   `comp == 0`, bump `k` and BFS it over `toR`, stamping `k` on every
   unlabelled planet reached.
4. Print `k`, then `comp[1 … n]` on one line.

**Invariant.** When pass 2 starts a flood at planet `s`, every SCC that
`s` can reach in `G` has already been labelled — so the flood over
`Gᴿ` from `s` is confined to `s`'s own SCC.

**Why that invariant holds.** Order planets by their SCC's maximum
finish time. For two SCCs `X → Y` in the condensation, `X`'s maximum
finish beats `Y`'s: a DFS entering `X` first must finish all of `Y`
before backing out, and a DFS entering `Y` first can never reach `X`
at all. So walking `order[]` backwards visits SCCs in topological
order of the condensation, and everything downstream is already taken.

**Why Kosaraju and not Tarjan at `n = 10⁵`.** Both are `O(n + m)` and
Tarjan does it in a single pass with half the memory. The deciding
factor is the stack. Tarjan is naturally recursive — its `low-link`
update happens *after* the child returns — so an iterative rewrite
needs a resume-point per frame and is genuinely fiddly under interview
pressure. Kosaraju's two passes are a plain DFS and a plain BFS, both
of which convert to flat `int[]` loops mechanically. At `n = 10⁵` a
recursive version is `10⁵` frames against the JVM's `~512 kB` default
stack, which CSES reports as a runtime error (toolkit trap 5). If you
insist on recursive Tarjan, wrap it in the toolkit's
`new Thread(null, Main::solve, "main", 1 << 26)`; the code below needs
no such rescue because nothing recurses.

**The one subtlety in iterative DFS.** Keep a per-planet cursor `it[u]`
into its CSR edge range and *never reset it*. Re-scanning `u`'s edges
every time `u` resurfaces on the stack turns the pass quadratic; the
cursor is what preserves the `O(n + m)` bound.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] stF = new int[n + 2], stR = new int[n + 2];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a;
            eb[i] = b;
            stF[a + 1]++;
            stR[b + 1]++;
        }
        for (int v = 0; v <= n; v++) {
            stF[v + 1] += stF[v];
            stR[v + 1] += stR[v];
        }
        int[] toF = new int[m], toR = new int[m];
        int[] pf = Arrays.copyOf(stF, n + 2);
        int[] pr = Arrays.copyOf(stR, n + 2);
        for (int i = 0; i < m; i++) {
            toF[pf[ea[i]]++] = eb[i];
            toR[pr[eb[i]]++] = ea[i];
        }

        // ---- pass 1: finish order, iterative DFS on G ----
        int[] it = Arrays.copyOf(stF, n + 1);   // edge cursor
        int[] stk = new int[n + 1];
        int[] order = new int[n];
        boolean[] vis = new boolean[n + 1];
        int oc = 0;
        for (int s = 1; s <= n; s++) {
            if (vis[s]) continue;
            vis[s] = true;
            int top = 0;
            stk[top++] = s;
            while (top > 0) {
                int u = stk[top - 1];
                if (it[u] < stF[u + 1]) {
                    int v = toF[it[u]++];       // cursor never resets
                    if (!vis[v]) {
                        vis[v] = true;
                        stk[top++] = v;
                    }
                } else {
                    order[oc++] = u;            // u is finished
                    top--;
                }
            }
        }

        // ---- pass 2: flood G reversed in reverse finish order ----
        int[] comp = new int[n + 1];
        int[] q = new int[n + 1];
        int k = 0;
        for (int i = n - 1; i >= 0; i--) {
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

        io.println(k);
        StringBuilder line = new StringBuilder();
        for (int v = 1; v <= n; v++) {
            line.append(comp[v]);
            if (v < n) line.append(' ');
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

        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Pairwise reachability | `O(n(n+m))` | `O(n+m)` | ~600 s — TLE |
| Reachability closure | `O(n³)` | `O(n²/64)` | `10¹⁵` — dead |
| Kosaraju, iterative | `O(n+m)` | `O(n+m)` | `6·10⁵` — AC |

Memory: two CSR graphs (`4 × int[2·10⁵]`), plus `it`, `stk`, `order`,
`q`, `comp` at `int[10⁵]` each — about 5.5 MB total.

---

## 7. Gotchas

- **The edge cursor must persist across re-visits.** `it[]` is
  initialised once from `stF` and only ever advances. Resetting it
  each time a node returns to the stack top silently makes pass 1
  `O(n·m)` and times out on the big tests.
- **Pass 2 walks `order[]` backwards.** Forwards gives you the sink
  SCCs first, the flood escapes its own component, and the whole
  galaxy collapses into one wrong kingdom. This is the single most
  common bug in a hand-written Kosaraju.
- **Do not recurse.** A path-shaped galaxy of `10⁵` planets overflows
  the default JVM stack, and CSES surfaces that as a runtime error
  rather than a wrong answer. Either stay iterative, as here, or use
  the toolkit's `1 << 26` stack thread. Toolkit trap 5.
- **Labels start at `1`, so `comp == 0` can mean "unassigned".** That
  one convention removes a separate `boolean[] done` array and the bug
  where you forget to set it.
- **Print the `n` labels with one `StringBuilder`, one line.** `10⁵`
  calls to `println` is toolkit trap 2 and will not fit in a second.
- **Self-loops and parallel teleporters are harmless.** Both passes
  ignore an already-visited target, so no de-duplication is needed.

---

## 8. Interview angle

- **The probe is "why does the reverse pass stay inside one SCC?"**
  Give the finish-time argument: for `X → Y` in the condensation, `X`
  finishes later, so processing by decreasing finish time visits the
  condensation in topological order and everything reachable onward is
  already labelled. If you cannot say this, you have memorised
  Kosaraju rather than understood it, and a good interviewer will find
  out in one question.
- **Expect "Tarjan or Kosaraju?"** The strong answer names the real
  trade-off: Tarjan is one pass and half the memory but resists
  iterative rewriting because low-link updates happen on the way back
  up; Kosaraju is two trivially iterative passes. At `n = 10⁵` in
  Java, "converts to a loop without thinking" is worth more than one
  extra pass over the edges.
- **Expect the follow-up "now condense and DP on the DAG."** That is
  literally CSES 1686 (Coin Collector), two problems along — label the
  SCCs, sum the weights per component, build the condensation, and run
  a longest-path DP in topological order.
- **Transfers to** 2-SAT (CSES 1684, where `x` and `¬x` in the same
  SCC means unsatisfiable), deadlock cycle detection, and dead-code or
  mutual-recursion analysis in compilers.
