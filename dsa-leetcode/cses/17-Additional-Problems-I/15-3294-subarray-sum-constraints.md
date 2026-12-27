# 15. Subarray Sum Constraints

> **CSES 3294** · [Task page](https://cses.fi/problemset/task/3294)
> **Difficulty** ★★★☆☆ · **Pattern** Prefix sums + weighted union-find
> **LeetCode cousin** Evaluate Division (399)
> **Harness** FastIO required — up to 6·10⁵ integers on input

---

## 1. The problem

Construct an array `x_1 … x_n` of integers satisfying `m` constraints.
Constraint `(l, r, s)` says `x_l + x_{l+1} + … + x_r = s`. Print any
valid array, or report that none exists.

**Input** — line 1: `n m`. Then `m` lines, each `l r s`.

**Output** — `YES` and a line of `n` integers, each in
`[-10¹⁵, 10¹⁵]`; otherwise `NO`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5000` |
| `m` | `0 ≤ m ≤ 2·10⁵` |
| `l, r` | `1 ≤ l ≤ r ≤ n` |
| `s` | `-10⁹ ≤ s ≤ 10⁹` |
| Time / memory | 1.00 s / 512 MB |

**Example**

```
Input        Output
5 3          YES
1 3 3        0 2 1 -1 3
3 5 3
4 4 -1
```

`0+2+1 = 3`, `1+(-1)+3 = 3`, and `x₄ = -1`. Any array satisfying all
three lines is accepted — the judge is a checker, not a diff.

---

## 2. What is really being asked

**Classify it first: this is a graph problem, not an array problem.**
Once you take prefix sums, every constraint becomes a statement about
exactly **two** quantities, and a pile of two-variable equalities is a
graph with weighted edges. Its home is
[04 — Graph Algorithms] — specifically the union-find chapter — with
the prefix-sum reflex from [02 — Sorting and Searching].

**The reframe.** Let `P_0 = 0` and `P_i = x_1 + … + x_i`. Then

```
x_l + … + x_r = s      ⇔      P_r − P_{l−1} = s
```

**Read it as:** a range sum is a difference of two prefix sums, so each
constraint pins the *relative* value of two nodes and says nothing
about either one absolutely.

- `P_i` — prefix sum after `i` elements; `P_0 = 0` by definition
- `l−1` and `r` — the two nodes the constraint touches

**Therefore the whole input is a graph on `n+1` nodes `0 … n`,** with
one edge per constraint carrying the required difference. Inside a
connected component, fixing any single node fixes every other node.
Across components nothing is forced, so each component is free to
choose its own base. The answer is `NO` exactly when some component
forces two contradictory values for the same node — a cycle whose
signed weights do not sum to zero.

**And the final step is trivial.** Having chosen every `P_i`, recover
`x_i = P_i − P_{i−1}`. No search, no optimisation.

---

## 3. Brute force

**The honest first idea.** This is a linear system: `m` equations in
`n` unknowns. Run Gaussian elimination over the integers, read off a
particular solution, or detect inconsistency.

**Cost.** Time `O(m · n²)`, space `O(m · n)`.

```
m · n  = 2·10⁵ × 5000 = 10⁹ matrix entries ⇒ 8 GB just to store it
m · n² = 5·10¹²  operations  ⇒  hours  ⇒  TLE and MLE together
```

**Read it as:** the matrix does not even fit in the 512 MB limit, so
elimination is out before we get to its running time.

**The second idea, and this is the one worth naming.** If you remember
difference constraints from Bellman–Ford, the reflex is: build a graph
with edges `P_{l−1} → P_r` of weight `s` and `P_r → P_{l−1}` of weight
`−s`, then run Bellman–Ford and report a negative cycle as `NO`.

```
V = n + 1 = 5001 ,  E = 2m = 4·10⁵
Bellman–Ford is O(V · E) = 5001 × 4·10⁵ = 2·10⁹  ⇒  ~20 s  ⇒  TLE
```

**It is also solving a harder problem than the one asked.**
Bellman–Ford exists for *inequalities* (`P_r − P_{l−1} ≤ s`), where
you genuinely need shortest paths. Here every constraint is an
**equality**, so a difference is either forced or unconstrained —
never merely bounded. Equality is a much cheaper relation: it is
exactly what union-find was built for.

---

## 4. Optimal approach

```
   x:        x₁    x₂    x₃    x₄    x₅
   P:     P₀    P₁    P₂    P₃    P₄    P₅
          └───────  sum 1..3  ──────┘
                 P₃ − P₀ = 3

   constraint (l, r, s)   ⇒   edge   P_{l−1} ──s──► P_r
```

The sample's three constraints build three components:

```
   comp A:   0 ──(3)──► 3 ──(−1)──► 4
   comp B:   2 ──(3)──► 5
   comp C:   1        (no constraint touches it)

   pin each component's root to 0:
        P = [ 0 , 0 , 0 , 3 , 2 , 3 ]
        x = [ 0 , 0 , 3 , −1 , 1 ]           (x_i = P_i − P_{i−1})
```

Check: `0+0+3 = 3` ✓, `3+(−1)+1 = 3` ✓, `x₄ = −1` ✓. Different from
the sample's printed array, and equally accepted.

**The data structure: union-find with potentials.** Each node `v`
stores `pot[v] = P_v − P_{par[v]}`, the offset to its parent. `find(v)`
compresses the path and accumulates the offsets, so afterwards
`pot[v] = P_v − P_root`.

Merging `u = l−1` and `v = r` with required `P_v − P_u = s`:

```
if root(u) == root(v):
        pot[v] − pot[u] must already equal s, else NO

else attach root(v) under root(u):
        pot[root(v)] = s + pot[u] − pot[v]
```

**Read it as:** the new root-to-root offset is whatever makes the
demanded difference come out right, given each node's known offset to
its own root.

- `pot[u]` — `P_u` minus the value of `u`'s current root
- roots always carry `pot = 0`, which is what makes the recursion
  bottom out

**The algorithm, in steps.**

1. Create `n+1` singleton nodes `0 … n`, all with `pot = 0`.
2. For each constraint `(l, r, s)`, `find(l−1)` and `find(r)`. Same
   root and `pot[r] − pot[l−1] ≠ s` ⇒ print `NO` and stop.
   Otherwise union by size, setting the new root offset as above.
3. After all constraints, `find(i)` for every `i`, giving
   `P_i = pot[i]` (each component's root is pinned to 0).
4. Print `YES`, then `x_i = P_i − P_{i−1}` for `i = 1 … n`.

**Invariant.** After processing the first `j` constraints, two nodes
share a root exactly when constraints `1 … j` force their difference,
and `pot[v] − pot[u]` equals that forced difference for every such
pair. So a contradiction is detected the moment it is created — you
never need a second pass.

**Why the printed values stay inside `[-10¹⁵, 10¹⁵]`.** A component
spans at most `n+1 = 5001` nodes, so a spanning-tree path holds at
most 5000 edges of magnitude `≤ 10⁹`:

```
|P_i| ≤ 5000 × 10⁹ = 5·10¹²      ⇒      |x_i| ≤ 10¹³
```

Comfortably inside the required window — but only because we pin each
root to 0 rather than to some arbitrary large constant.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] par, sz, stk;
    static long[] pot;              // pot[v] = P_v - P_par[v]

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();
        par = new int[n + 1];
        sz = new int[n + 1];
        pot = new long[n + 1];
        stk = new int[n + 2];
        for (int i = 0; i <= n; i++) { par[i] = i; sz[i] = 1; }

        boolean ok = true;
        for (int q = 0; q < m; q++) {
            int u = io.nextInt() - 1;      // node l-1
            int v = io.nextInt();          // node r
            long s = io.nextInt();
            if (!ok) continue;             // still must drain input
            int ru = find(u), rv = find(v);
            if (ru == rv) {
                if (pot[v] - pot[u] != s) ok = false;
                continue;
            }
            long d = s + pot[u] - pot[v];  // P_rv - P_ru
            if (sz[ru] < sz[rv]) {         // union by size
                par[ru] = rv;
                pot[ru] = -d;
                sz[rv] += sz[ru];
            } else {
                par[rv] = ru;
                pot[rv] = d;
                sz[ru] += sz[rv];
            }
        }
        if (!ok) {
            io.println("NO");
            io.flush();
            return;
        }
        for (int i = 0; i <= n; i++) find(i);   // pot[i] = P_i now
        io.println("YES");
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= n; i++) {
            if (i > 1) sb.append(' ');
            sb.append(pot[i] - pot[i - 1]);
        }
        io.println(sb);
        io.flush();
    }

    // iterative find with path compression (trap 5)
    static int find(int v) {
        int top = 0;
        while (par[v] != v) { stk[top++] = v; v = par[v]; }
        int root = v;
        long acc = 0;
        for (int i = top - 1; i >= 0; i--) {
            int u = stk[i];
            acc += pot[u];            // offset to root, folded up
            pot[u] = acc;
            par[u] = root;
        }
        return root;
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n=5000, m=2·10⁵ |
|---|---|---|---|
| Gaussian elimination | `O(m n²)` | `O(m n)` | MLE, then TLE |
| Bellman–Ford | `O(n m)` | `O(m)` | ~20 s, TLE |
| Weighted union-find | `O((n+m) α)` | `O(n)` | ~0.03 s, AC |

`α` is the inverse Ackermann function — at most 4 for any input that
fits in this universe, so treat the whole thing as linear.

---

## 7. Gotchas

- **`P_0` is a real node.** The array has `n` entries but the graph has
  `n+1` nodes. Forgetting node 0 silently loses every constraint that
  starts at `l = 1`.
- **Potentials must be `long`.** A component can chain 5000 edges of
  `10⁹`, reaching `5·10¹²` — 2000× past `int` (trap 3).
- **Keep reading input after the first contradiction.** Returning early
  from inside the loop leaves unread bytes; harmless on CSES, fatal in
  a multi-test harness. The solution sets a flag and drains.
- **`find` must be iterative or the stack dies.** A degenerate chain of
  5000 parents is survivable recursively, but the iterative version
  costs three lines and removes the question (trap 5).
- **Path compression and potentials must be updated together.** If you
  compress `par` without folding `pot` up to the new root, every later
  difference silently reads the wrong base.
- **Unconstrained components get 0, not garbage.** Node 1 in the
  sample belongs to no constraint; pinning it to 0 gives `x₁ = x₂ = 0`,
  valid and small. The degenerate case `m = 0` then prints `YES` and
  `n` zeros, which is exactly right.

---

## 8. Interview angle

- **The probe is the prefix-sum reframe.** "Sum over `[l, r]` equals
  `s`" is an `n`-variable equation until you say `P_r − P_{l−1} = s`,
  at which point it is a two-variable equation and the whole problem
  collapses into graph connectivity. Say it before you touch a data
  structure.
- **The follow-up is inequalities**: `x_l + … + x_r ≤ s`. Union-find
  dies instantly — differences are now bounded, not forced — and the
  right answer becomes the difference-constraint system solved by
  Bellman–Ford or SPFA, with a negative cycle meaning infeasible.
  Knowing *which* of the two tools each version needs is the point.
- **The second follow-up is online**: constraints arrive one at a time
  and you must answer "is the system still consistent?" after each.
  Weighted union-find already does that; Gaussian elimination does
  not. If they then add deletions, you are into offline dynamic
  connectivity with rollback — no path compression, union by size
  only.
- **Transfers to** LeetCode 399 (Evaluate Division — the same
  structure with ratios instead of differences, so multiply where we
  add), 990 (Satisfiability of Equality Equations), 1697 (Checking
  Existence of Edge Length Limited Paths).
