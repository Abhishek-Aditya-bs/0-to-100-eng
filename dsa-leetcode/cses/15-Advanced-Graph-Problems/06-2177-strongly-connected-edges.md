# 06. Strongly Connected Edges

> **CSES 2177** · [Task page](https://cses.fi/problemset/task/2177)
> **Difficulty** ★★★★★ · **Pattern** Robbins' theorem: DFS orientation + bridges
> **LeetCode cousin** Critical Connections in a Network (LC 1192) is
> the bridge half; nothing on LC covers the orientation half
> **Harness** FastIO required

---

## 1. The problem

Given an undirected graph, choose a direction for every edge so that
the resulting directed graph is **strongly connected** — every node
reachable from every other node. Print the orientation, or
`IMPOSSIBLE`.

**Input.** First line `n` and `m`. Then `m` lines `a b`. The graph is
simple: no self-loops, no repeated edges.

**Output.** `m` lines; line `i` gives `a b`, the direction chosen for
edge `i`. Any valid orientation is accepted. If none exists, print
`IMPOSSIBLE`.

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
3 3
1 2
1 3
2 3

Output
1 2
2 3
3 1
```

The triangle becomes a directed 3-cycle, so every node reaches every
other. `2 1 / 1 3 / 3 2` — the cycle traversed the other way round —
is equally accepted.

---

## 2. What is really being asked

**Two questions are hiding in one sentence: when is it possible, and
how do you build it?** They have separate answers, and you need both.

**Feasibility is Robbins' theorem (1939).** An undirected graph has a
strongly connected orientation **if and only if** it is connected and
has **no bridge** — no single edge whose removal disconnects the
graph. The "only if" half is easy to see: orient a bridge `u → v` and
nothing on `u`'s side is reachable from `v`'s side, because the bridge
was the only crossing. Orient it the other way and the other side is
stranded.

**Construction is the DFS tree.** Run a depth-first search. Orient
every **tree edge parent → child** (downwards) and every **back edge
descendant → ancestor** (upwards). Every node then reaches its subtree
by walking down, and — if no bridge exists — climbs back out along a
back edge. That is the whole construction.

**So the composed pair is: Tarjan's low-link bridge detection + the
DFS-tree orientation rule**, and the beautiful part is that one single
DFS produces both. You orient each edge the first time you walk it,
and you compute `low[]` on the way back up.

---

## 3. Brute force

**The literal brute force** tries both directions for each edge and
tests strong connectivity on each candidate.

**Cost.** Time `O(2ᵐ · (n + m))`, space `O(n + m)`.

```
m = 2·10⁵  ⇒  2ᵐ candidate orientations
2^200000 has about 60 000 decimal digits  ⇒  not a strategy
```

**The plausible-looking shortcut that is wrong.** "A strong
orientation needs every node to have in-degree and out-degree at least
`1`, so check `deg(v) ≥ 2` for all `v`." That test is **necessary but
not sufficient**, and the counterexample is small enough to draw:

```
   2       4          two triangles joined by one edge
   │╲     ╱│          every degree is 2 or 3, so ≥ 2 everywhere
   │ 1───3 │          but edge 1—3 is a bridge  ⇒  IMPOSSIBLE
   │╱     ╲│
   5       6          edges 1-2, 2-5, 5-1, 1-3, 3-4, 4-6, 6-3
```

**Read it as:** local degree tells you nothing about global
connectivity. The obstruction is a single edge carrying all the
traffic between two halves, and only a bridge search finds it.

**Orienting by label** — the trick that solves 05 in this folder — is
also wrong here, and instructively so: it produces an *acyclic*
digraph, which is the exact opposite of strongly connected.

---

## 4. Optimal approach

```
 DFS from node 1                tree edge ▼ down, back edge ▲ up

      1
      │▼                 from 4 you climb back to 2 on the back
      2 ◄─────┐          edge, and from 2 you walk down to 4 on
      │▼      │          the tree path ⇒ 2, 3, 4 mutually reach
      3       │
      │▼      │          delete the back edge and 2—3 becomes a
      4 ──────┘          bridge: 3 and 4 can never get back up

 bridge = a tree edge u → v such that NO back edge from v's
          subtree lands on u or higher
        = low[v] > tin[u]
```

- `tin[v]` — the step number at which DFS first entered `v`
- `low[v]` — the smallest `tin` reachable from `v`'s subtree using
  subtree tree-edges plus at most one back edge

**Read `low[v] > tin[u]` as:** everything `v`'s subtree can climb to
is still strictly below `u` in entry order, so the edge `u — v` is the
only rope out — a bridge.

**The steps.**

1. Store the graph in CSR with `2m` slots, so that directed slots `e`
   and `e ^ 1` are the two halves of undirected edge `e >> 1`.
2. Iterative DFS from node `1`, carrying a per-node cursor `it[u]`
   into its adjacency list so the loop resumes exactly where
   recursion would. `n = 10⁵` makes recursion a `StackOverflowError`
   (trap 5); this file uses the explicit stack, toolkit fix B.
3. The first time an edge id is walked — in either direction — mark
   `used[id]` and record the orientation `u → v`. That single flag
   replaces the usual "skip the edge you came in on" rule and is
   exactly what makes tree edges point down and back edges point up.
4. If `v` was unvisited, it is a tree edge: stamp `tin`/`low` and
   push. Otherwise it is a back edge: `low[u] = min(low[u], tin[v])`.
5. When `u` pops, fold `low[u]` into its parent `p`, and if
   `low[u] > tin[p]` raise the bridge flag.
6. `IMPOSSIBLE` if a bridge was found, or if any node still has
   `tin == 0` (the graph was disconnected). Otherwise print the `m`
   recorded orientations.

**Invariant.** Every undirected edge is written into `oa/ob` exactly
once, on the first DFS traversal of it, and at that moment `u` is an
ancestor-or-equal of `v` in the DFS tree when `v` is new, and a strict
descendant of `v` when `v` is old. Tree edges therefore all point
away from the root and back edges all point toward it.

**Why that orientation is strongly connected when no bridge exists.**
Every node reaches the root: climb tree edges until you reach a node
whose parent edge is covered by some back edge from below — and
bridgelessness says *every* tree edge is covered, so you never get
stuck. And the root reaches every node by walking down the tree. Root
reachable from all, all reachable from root ⇒ strongly connected.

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

        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[2 * m], to = new int[2 * m];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            int e = 2 * i;                 // e and e^1 are one edge
            to[e] = b; nxt[e] = head[a]; head[a] = e;
            to[e + 1] = a; nxt[e + 1] = head[b]; head[b] = e + 1;
        }

        int[] it = new int[n + 1];         // per-node edge cursor
        System.arraycopy(head, 0, it, 0, n + 1);
        int[] tin = new int[n + 1], low = new int[n + 1];
        int[] st = new int[n + 1];
        boolean[] used = new boolean[m];
        int[] oa = new int[m], ob = new int[m];
        int timer = 0, top = 0;
        boolean bridge = false;

        tin[1] = low[1] = ++timer;
        st[top++] = 1;
        while (top > 0) {               // iterative DFS (trap 5)
            int u = st[top - 1];
            int e = it[u];
            if (e != -1) {
                it[u] = nxt[e];
                int id = e >> 1;
                if (used[id]) continue;  // oriented from far end
                used[id] = true;
                int v = to[e];
                oa[id] = u; ob[id] = v;    // orient u -> v
                if (tin[v] == 0) {
                    tin[v] = low[v] = ++timer;
                    st[top++] = v;         // tree edge, descend
                } else if (tin[v] < low[u]) {
                    low[u] = tin[v];       // back edge climbs
                }
            } else {
                top--;
                if (top > 0) {
                    int p = st[top - 1];
                    if (low[u] < low[p]) low[p] = low[u];
                    if (low[u] > tin[p]) bridge = true;
                }
            }
        }

        boolean ok = !bridge;
        for (int v = 1; v <= n && ok; v++)
            if (tin[v] == 0) ok = false;      // disconnected
        if (!ok) { io.println("IMPOSSIBLE"); io.flush(); return; }

        for (int i = 0; i < m; i++) {
            io.print(oa[i]); io.print(" "); io.println(ob[i]);
        }
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        void print(Object o)   { sb.append(o); }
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All orientations | `O(2ᵐ(n+m))` | `O(n+m)` | astronomically TLE |
| Degree check only | `O(n+m)` | `O(n)` | fast but **wrong** |
| DFS + low-link | `O(n+m)` | `O(n+m)` | `0.12 s` measured |

Measured locally at `n = 10⁵`, `m = 2·10⁵`, and again on a bare cycle
of `10⁵` nodes — the deepest DFS this input size allows — at `0.10 s`,
including JVM startup.

---

## 7. Gotchas

- **Recursion is the number-one killer here.** A cycle of `10⁵` nodes
  is a legal, feasible input with DFS depth `10⁵`. Use the explicit
  stack above, or wrap the solve in
  `new Thread(null, Main::solve, "main", 1 << 26)`.
- **Skip the parent by *edge id*, not by vertex.** `if (v == parent)
  continue` silently mis-handles a second edge between the same pair.
  The `used[id]` flag is immune and doubles as the orientation record.
- **The bridge test is `low[v] > tin[u]`, strictly.** With `≥`, every
  tree edge looks like a bridge and you print `IMPOSSIBLE` on the
  triangle.
- **Bridgeless is not enough — you also need connected.** A graph of
  two disjoint triangles has no bridge at all, and is still
  `IMPOSSIBLE`. Check `tin[v] != 0` for every `v` separately.
- **Back edges fold in `tin[v]`; tree edges fold in `low[v]`.** On a
  back edge `v` is an *ancestor*, so its `low` is not final yet —
  reading it mixes in values that need two back edges to reach and
  can hide a real bridge.
- **Print `IMPOSSIBLE` alone, and nothing else** — no partial
  orientation before it, which is easy to leak if you print inside
  the DFS instead of buffering into `oa/ob`.
- **If you do not trust your low-link at 2 a.m.**, orient by DFS
  anyway and then verify: one forward traversal and one reverse
  traversal from node `1`, both must reach `n` nodes. That is `O(n+m)`
  and turns a subtle proof into a test.

---

## 8. Interview angle

- Naming **Robbins' theorem** and stating it as "connected and
  bridgeless" is most of the interview. It is literally the one-way
  street problem: which town can make every street one-way and still
  let you drive anywhere?
- The follow-up is "find the bridges" on its own — LC 1192, Critical
  Connections — and then "what if I let you keep a few streets
  two-way?" The answer is that the bridges are exactly the streets
  that must stay two-way.
- The deep follow-up is **Nash-Williams' orientation theorem**: every
  `2k`-edge-connected graph has a `k`-arc-connected orientation.
  Robbins is the case `k = 1`. You are not expected to prove it; you
  are expected to know the shape of the generalisation.
- The engineering probe is depth. If you write recursive DFS on
  `n = 10⁵` without mentioning the stack, that is the note the
  interviewer writes down.
