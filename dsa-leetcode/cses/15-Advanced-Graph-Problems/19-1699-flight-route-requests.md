# 19. Flight Route Requests

> **CSES 1699** · [Task page](https://cses.fi/problemset/task/1699)
> **Difficulty** ★★★★★ · **Pattern** DSU weak components + directed cycle test
> **LeetCode cousin** none — pure CP (LC 1557 *Minimum Vertices to Reach All
> Nodes* is the closest shape, and it is far easier)
> **Harness** FastIO required

## 1. The problem

There are `n` cities with airports and **no** flights yet. Request `(a, b)`
says a traveller must be able to get from `a` to `b`, changing planes freely
on the way. Every connection is **one-way**. Build as few as possible.

**Input.** First line: `n` and `m`. Then `m` lines, each a request `a b`.

**Output.** One integer: the minimum number of one-way connections.

| Quantity | Bound |
|---|---|
| `n` (cities) | `1 ≤ n ≤ 10⁵` |
| `m` (requests) | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |

**Example**

```
Input                    Output
4 5                      4
1 2
2 3
2 4
3 1
3 4
```

Build `1→2`, `2→3`, `2→4`, `3→1`. Five requests, four connections: the fifth
request `3→4` rides the ring `3→1→2→4`.

## 2. What is really being asked

**Strip the airline story.** You are handed a binary relation `R` on the
cities and asked for the **smallest digraph whose reachability contains `R`**.
Contains, not equals — extra reachability is free, and that freedom is the
whole problem.

**The trap is thinking edge-by-edge.** The sample already keeps only 4 of 5
requested pairs. Worse, the optimum may use a connection **nobody requested**:
for `1→2, 2→1, 3→4, 4→3, 1→3` the cheapest answer is the ring `1→2→3→4→1`,
and `4→1` appears in no request.

**So think in blobs, not edges.** In any solution the cities split into
strongly connected blobs forming a DAG. A blob of size `k ≥ 2` costs `k`
connections (a ring is the cheapest strongly connected digraph), a blob of
size 1 costs nothing, and chaining `q` blobs costs `q − 1` more.

**Two ideas compose here.** A **DSU** finds the weakly connected components —
the units that can be priced independently. A **directed-cycle test** (DFS
colouring, equivalently an SCC scan) decides the one bit each component's
price depends on.

## 3. Brute force

**The honest first answer is `m`:** one connection per request. Correct, never
optimal once a request is implied by others. So you improve it out loud:
*"keep the `m` request edges, then delete them one at a time — if `b` is still
reachable from `a` without the edge, the deletion was free."*

**Cost.** One reachability check per trial deletion, `O(n + m)`, `m` times.

```
m · (n + m) = 2·10⁵ × 3·10⁵ = 6·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~600 s  ⇒  TLE (limit 1.00 s)
```

**And it is not even correct**, because it only ever considers subsets of the
requested edges. On `1↔2, 3↔4, 1→3` no deletion is free (best subset: 5) yet
the true optimum is 4. A search that cannot express the answer never finds it.

**True brute force** — all subsets of the `n(n−1)` possible connections, in
increasing size — is `2^(n²)`: a fine `n ≤ 5` oracle (it is how the formula
below was checked), hopeless as a submission.

## 4. Optimal approach

Work one **weakly connected component** of the request digraph at a time —
ignore arrow directions to find them. Different components never help each
other: linking them only adds connections.

Inside a component with `s` cities, a solution is described by its blobs:

```
   component (s = 5, one requested cycle 1→2→3→1)

        blob A = {1,2,3}        blob B={4}   blob C={5}
        ┌───────────────┐
        │   1 ──► 2     │        ┌───┐        ┌───┐
        │   ▲      │    │  ────► │ 4 │ ─────► │ 5 │
        │   └── 3 ◄┘    │        └───┘        └───┘
        └───────────────┘
          ring: 3 edges           +1 link       +1 link   = 5
```

**Step 1 — price one blob layout.** With `q` blobs of which `t` are single
cities, the cost is

```
cost = (sum of sizes of blobs with size ≥ 2) + (q - 1)
     = (s - t) + (q - 1)
     = s - 1 + (number of blobs of size ≥ 2)
```

**Read it as:** a component costs `s − 1`, plus one extra connection for every
strongly connected blob you are forced to build.

- `s` — cities in this weak component; `t` — blobs that are a single city
- `q` — blobs in the solution; `q − 1` — links chaining them in topo order

**Step 2 — the sizes cancel.** The right-hand side never mentions how *big*
the blobs are. Swallowing a lone city into a neighbouring ring costs one ring
edge and saves one link edge: net zero. Only the **count** of blobs of size
≥ 2 matters, so minimise that.

**Step 3 — zero or one, never more.** If the component's requests are acyclic,
take a topological order `v1 … vs` and build the path `v1→v2→…→vs`: every
request points forward, so `s − 1` connections cover everything, zero blobs.

If the component holds even one directed cycle, those cities must be mutually
reachable, so a blob of size ≥ 2 is forced. One always suffices: merge every
cycle, plus every city on a path between two merged cities, into a single
ring. Merging only adds reachability, so nothing breaks and the quotient
stays a DAG.

**Step 4 — the lower bound.** Every city in a blob of size ≥ 2 needs
out-degree ≥ 1 inside it, and the blob DAG needs `q − 1` links to stay
connected: the `cost` line above, read as an inequality. So `s − 1 + [cycle]`
is minimal, not merely achievable.

**Step 5 — add up.**

```
answer = n - W + Z

W = number of weakly connected components (isolated cities count)
Z = number of those components containing a directed cycle
```

**Read it as:** every city costs one connection, except one free city per
component, plus a penalty per component whose requests loop back on themselves.

- `W` — components of the *undirected* view of the requests
- `Z` — how many of those contain a *directed* cycle

**Invariant.** Each DSU root carries exactly two facts — its component's size
and whether that component's request digraph has a back edge — and those two
facts fully determine its price.

**Finding `Z`.** One iterative DFS, three colours: white (unseen), grey (on
the current path), black (finished). An edge into a **grey** vertex is a back
edge, hence a directed cycle — mark that vertex's DSU root. An edge into a
black vertex proves nothing. Tarjan marking every SCC of size ≥ 2 computes the
same bit with more code.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] par, sz;

    static int find(int x) {
        while (par[x] != x) {
            par[x] = par[par[x]];      // path halving
            x = par[x];
        }
        return x;
    }

    static void union(int a, int b) {
        a = find(a); b = find(b);
        if (a == b) return;
        if (sz[a] < sz[b]) { int t = a; a = b; b = t; }
        par[b] = a; sz[a] += sz[b];
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        par = new int[n + 1]; sz = new int[n + 1];
        for (int i = 1; i <= n; i++) { par[i] = i; sz[i] = 1; }
        int[] start = new int[n + 2];
        int cnt = 0;
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            if (a == b) continue;          // a->a needs no flight
            ea[cnt] = a; eb[cnt] = b; cnt++;
            start[a + 1]++;                // out-degree tally
            union(a, b);                   // weak component
        }
        for (int v = 1; v <= n; v++) start[v + 1] += start[v];
        int[] pos = new int[n + 2];
        System.arraycopy(start, 0, pos, 0, n + 2);
        int[] adj = new int[cnt];          // CSR adjacency
        for (int i = 0; i < cnt; i++) adj[pos[ea[i]]++] = eb[i];

        byte[] color = new byte[n + 1];    // 0 white 1 grey 2 black
        int[] it = new int[n + 1];         // per-vertex edge cursor
        int[] stk = new int[n + 1];
        boolean[] cyc = new boolean[n + 1];   // keyed by DSU root
        for (int s = 1; s <= n; s++) {
            if (color[s] != 0) continue;
            int sp = 0;
            color[s] = 1; it[s] = start[s]; stk[sp++] = s;
            while (sp > 0) {                  // iterative DFS
                int v = stk[sp - 1];
                if (it[v] < start[v + 1]) {
                    int w = adj[it[v]++];
                    if (color[w] == 0) {
                        color[w] = 1;
                        it[w] = start[w];
                        stk[sp++] = w;
                    } else if (color[w] == 1) {
                        cyc[find(v)] = true;  // back edge -> cycle
                    }
                } else {
                    color[v] = 2; sp--;
                }
            }
        }
        int comps = 0, cyclic = 0;
        for (int v = 1; v <= n; v++) {
            if (find(v) == v) { comps++; if (cyc[v]) cyclic++; }
        }
        io.println(n - comps + cyclic);
        io.flush();
    }

    // ---------- reusable harness ----------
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

## 6. Complexity

`α` is DSU's inverse Ackermann factor — at most 4 for any real input.

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Print `m` | `O(m)` | `O(1)` | fast, wrong answer |
| Delete-if-redundant | `O(m(n+m))` | `O(n+m)` | ~600 s, TLE and wrong |
| DSU + cycle DFS | `O((n+m) α)` | `O(n+m)` | ~0.08 s, AC |

## 7. Gotchas

- **Recursion depth.** A request chain `1→2→…→10⁵` is a path graph and a
  recursive DFS blows the 512 kB JVM stack (toolkit trap 5). This code uses an
  explicit `int[] stk` plus a per-vertex edge cursor `it[]`; the `1 << 26`
  stack thread would also work, but the iterative body is three lines.
- **Grey, not merely visited.** Flagging a cycle on *any* edge to a visited
  vertex is the classic bug — forward and cross edges land on black vertices.
  `1→2, 1→3, 2→3` would then print 3 instead of 2.
- **Self-loops.** A request `a a` is satisfied by staying put, so drop it;
  counting it as a cycle adds a phantom connection.
- **Mark by DSU root.** Every `union` happens while reading input, before the
  DFS, so roots are final when `cyc[find(v)] = true` runs. Swap the two phases
  and the count silently rots.
- **Isolated cities are components** of size 1 contributing `1 − 1 = 0`.
  Looping `v = 1..n` and testing `find(v) == v` handles them free; looping
  only over cities seen in requests does not.

## 8. Interview angle

- **The probe is "how much of the input does your cost actually depend on?"**
  Writing the `cost = s − 1 + #blobs` accounting and watching the sizes cancel
  is *deriving* the answer; pattern-matching "SCC problem" and reaching for a
  condensation DP is not.
- **Expect "why not just orient the requested edges?"** Answer with the
  `1↔2, 3↔4, 1→3` instance, where the optimum uses an edge nobody asked for.
  Memorise those four cities — they are why this problem is rated hard.
- **Name the NP-hard neighbour.** Minimum *equivalent* digraph (preserve
  reachability exactly) is NP-hard; this is tractable only because you are
  allowed to *add* reachability. Saying so shows you know the boundary.
- **Transfers to** LC 1557 *Minimum Vertices to Reach All Nodes* — the same
  blob-with-no-incoming-edge argument, restricted to DAGs.
