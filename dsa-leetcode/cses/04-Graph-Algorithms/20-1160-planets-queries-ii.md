# 20. Planets Queries II

> **CSES 1160** · [Task page](https://cses.fi/problemset/task/1160)
> **Difficulty** ★★★★☆ · **Pattern** Functional graph decomposition
> plus binary lifting
> **LeetCode cousin** none — pure CP. LC 2836 is the closest: binary
> lifting over the same successor-graph shape
> **Harness** FastIO required

---

## 1. The problem

Every planet has exactly one outgoing teleporter. Answer `q` queries:
what is the minimum number of teleportations from planet `a` to planet
`b`, or `-1` if `b` is unreachable from `a`?

**Input.** First line `n` and `q`. Second line `t₁ … tₙ` — each
planet's teleporter destination. Then `q` lines `a b`.

**Output.** One number per query: the hop count, or `-1`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `tᵢ` | `1 ≤ tᵢ ≤ n` |
| `a`, `b` | `1 ≤ a,b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
5 3
2 3 2 3 2
1 2
1 3
1 4

Output
1
2
-1
```

Teleporters `2→3` and `3→2` form a cycle; planets `1`, `4` and `5`
hang off it. From `1` you reach `2` in one hop and `3` in two. Planet
`4` feeds *into* the cycle, so nothing on or beyond the cycle can ever
reach it — hence `-1`.

---

## 2. What is really being asked

**There is exactly one route, so "minimum" is a lie.** Out-degree one
means the walk from `a` is forced: you either hit `b` or you never do.
So this is not a shortest-path problem at all — no BFS, no Dijkstra.
It is "does the orbit of `a` contain `b`, and at what index".

**The shape does all the work.** A functional graph splits into
disjoint cycles with trees hanging off them, edges pointing toward
the cycle — the classic rho. Every node therefore has two coordinates:
which cycle it eventually falls into, and how far above the cycle it
sits.

**That splits the query into exactly two cases.** If `b` is on a
cycle, `a` must fall into that same cycle, and the answer is "climb
down to the cycle, then walk around it". If `b` is a tree node, `a`
must sit strictly below `b` in the same tree, and the answer is a
depth difference — an *ancestor test*, which is what binary lifting
from CSES 1750 is for.

**Nothing on a cycle can reach a tree node.** Cycle nodes only point
to cycle nodes. That one observation kills half the `-1` cases before
you write any code.

---

## 3. Brute force

**The honest first idea: walk from `a` and stop when you see `b` or
repeat yourself.** The walk is forced, so at most `n` hops settle it.

**Cost.** Time `O(q · n)`, space `O(n)`.

```
q · n = 2·10⁵ × 2·10⁵ = 4 × 10¹⁰ hops
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
budget 10⁸  ⇒  per query you may spend ~500 operations, not 10⁵
```

**Read it as:** the anti-test is a single cycle of length `2·10⁵` with
`b` one hop behind `a`, queried `2·10⁵` times — every query walks
almost the whole graph.

- `q · n` — worst-case hops when the graph is one giant cycle
- `500` — the operations-per-query budget that forces preprocessing

**The near-miss: binary lifting alone.** You could binary-search the
hop count if reachability were monotone — it is not. Once you enter a
cycle you keep returning, so "have I passed `b` yet" has no monotone
predicate to bisect on. Lifting is part of the answer, not all of it.

---

## 4. Optimal approach

Decompose the graph once into cycles plus hanging trees, then answer
each query in `O(log n)` or `O(1)` depending on which case it is.

```
   t = [2, 3, 2, 3, 2]

     ┌───┐ dep 1        ┌───┐ dep 1
     │ 1 │              │ 5 │
     └─┬─┘              └─┬─┘
       └────────┬─────────┘
                ▼
            ┌───────┐  cpos 0        ┌───┐ dep 1
            │   2   │◄───────────────┤ 4 │
            └───┬───┘                └───┘
                │  ▲            (4 points INTO the cycle,
                ▼  │             so nothing reaches 4)
            ┌───────┐  cpos 1
            │   3   │
            └───────┘   clen = 2

   case A  b on the cycle:
       dep[a] hops down, then (cpos[b] − cpos[root[a]]) mod clen
   case B  b in a tree:
       answer = dep[a] − dep[b], but ONLY if b is a's ancestor
```

**Read it as:** every node knows how far it is above its cycle
(`dep`), which cycle node it lands on (`root`), and, for cycle nodes,
its index around the cycle (`cpos`). Those four arrays answer every
query with arithmetic.

- `dep[v]` — hops from `v` until it first touches a cycle; `0` on a
  cycle
- `root[v]` — the cycle node `v` first lands on
- `cid[v]`, `cpos[v]` — which cycle, and the position around it;
  `cid = 0` means "not on any cycle"

**Steps.**

1. Read `t` into `up[0]` and build the binary-lifting table exactly as
   in CSES 1750, but only `LOG = 18` rows — the largest jump ever
   needed is a depth difference, and `2¹⁸ > 2·10⁵`.
2. Decompose. For each unvisited start, walk forward pushing nodes
   onto an explicit `path[]` array until you meet a node that is
   already marked. If it is marked *on the current walk*, you have
   closed a fresh cycle: everything from its position to the top of
   `path` is that cycle — stamp `cid`, `cpos`, `root`, `clen`.
3. Whatever remains on `path` is a tree tail. Walk it back to front
   setting `dep[u] = dep[t[u]] + 1` and `root[u] = root[t[u]]`.
4. Query, `b` on a cycle: fail unless `cid[root[a]] = cid[b]`, else
   answer `dep[a] + ((cpos[b] − cpos[root[a]]) mod clen)`.
5. Query, `b` in a tree: let `d = dep[a] − dep[b]`. Fail if `d < 0`.
   Otherwise lift `a` by `d` and answer `d` only if you land on `b`.

**Invariant.** When a node is popped off `path` in step 3, its
successor's `dep` and `root` are already final — because the walk
visits nodes in the order they are entered, so the successor was
resolved either in this walk's cycle step or in an earlier walk.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        final int LOG = 18;          // 2^18 = 262144 > n = 2e5

        int[][] up = new int[LOG][n + 1];
        int[] t = up[0];             // row 0 IS the teleporter array
        for (int v = 1; v <= n; v++) t[v] = io.nextInt();
        for (int j = 1; j < LOG; j++) {
            int[] p = up[j - 1], c = up[j];
            for (int v = 1; v <= n; v++) c[v] = p[p[v]];
        }

        int[] state = new int[n + 1];   // 0 new, 1 walking, 2 done
        int[] path = new int[n + 1];
        int[] cid = new int[n + 1], cpos = new int[n + 1];
        int[] dep = new int[n + 1], root = new int[n + 1];
        int[] clen = new int[n + 1];
        int nc = 0;

        for (int s = 1; s <= n; s++) {
            if (state[s] != 0) continue;
            int top = 0, v = s;
            while (state[v] == 0) {     // forced walk, no recursion
                state[v] = 1;
                path[top++] = v;
                v = t[v];
            }
            int total = top;
            if (state[v] == 1) {        // closed a brand-new cycle
                int j = top - 1;
                while (path[j] != v) j--;
                nc++;
                clen[nc] = top - j;
                for (int i = j; i < top; i++) {
                    int u = path[i];
                    cid[u] = nc;
                    cpos[u] = i - j;
                    root[u] = u;
                }
                top = j;                // what is left is tree tail
            }
            for (int i = top - 1; i >= 0; i--) {
                int u = path[i], nx = t[u];
                dep[u] = dep[nx] + 1;
                root[u] = root[nx];
            }
            for (int i = 0; i < total; i++) state[path[i]] = 2;
        }

        while (q-- > 0) {
            int a = io.nextInt(), b = io.nextInt();
            if (cid[b] != 0) {          // case A: b is on a cycle
                int r = root[a];
                if (cid[r] != cid[b]) { io.println(-1); continue; }
                int go = cpos[b] - cpos[r];
                if (go < 0) go += clen[cid[b]];
                io.println(dep[a] + go);
            } else {                    // case B: b is a tree node
                int d = dep[a] - dep[b];
                if (d < 0) { io.println(-1); continue; }
                int x = a, k = d;
                for (int j = 0; k != 0; j++, k >>= 1)
                    if ((k & 1) != 0) x = up[j][x];
                io.println(x == b ? d : -1);
            }
        }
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
| Walk per query | `O(q·n)` | `O(n)` | `4·10¹⁰` — TLE |
| Decompose + lifting | `O((n+q) log n)` | `O(n log n)` | `7·10⁶` — AC |

Build `18 n = 3.6·10⁶` writes and `18 × 2·10⁵ × 4 B = 14 MB`; the
decomposition is a single `O(n)` sweep; each query is at most 18
lookups.

---

## 7. Gotchas

- **The cycle scan must be iterative.** A recursive "walk until
  visited" on a `2·10⁵`-node tail is `2·10⁵` stack frames against a
  ~512 kB default stack — toolkit trap 5, a `StackOverflowError`, not
  a TLE. The explicit `path[]` array above is the fix; the `1 << 26`
  stack thread is the alternative if you insist on recursion.
- **Three states, not a boolean.** `visited` alone cannot tell "on the
  current walk" from "finished in an earlier walk", and you need that
  distinction to know whether you just closed a *new* cycle or merely
  ran into an old one. Two states silently invents duplicate cycles.
- **`cid = 0` must mean "not on a cycle", so number cycles from 1.**
  Starting the counter at `0` makes the first cycle indistinguishable
  from every tree node, and case A and case B swap for those queries.
- **Mod the cycle step, do not loop it.** `cpos[b] − cpos[r]` can be
  negative; add `clen` once. Walking around the cycle instead
  reintroduces the `O(n)` per query you just eliminated.
- **`-1` is the exact output, not `IMPOSSIBLE`.** Its sibling CSES
  1680 uses the word; this one uses the number.
- **`LOG = 18` here, `LOG = 30` in CSES 1750.** The bound is the
  largest jump you actually perform: a depth difference (`< n`) here
  versus a query's raw `k` (`≤ 10⁹`) there. Copying 30 rows across
  costs 10 MB for nothing.

---

## 8. Interview angle

- **The probe is case analysis, not cleverness.** State the rho shape
  first, then enumerate: target on a cycle, target in a tree, and
  note that a cycle node can never reach a tree node. Interviewers
  reward the enumeration more than the lifting table.
- **Expect "prove the walk is forced".** Out-degree exactly one means
  there is a unique outgoing edge, so there is a unique walk from
  `a` — "minimum" is decoration. Saying this out loud is how you
  justify skipping BFS in a problem that looks like shortest path.
- **Follow-up: O(1) per query instead of O(log n).** Run an iterative
  DFS over the *reversed* tree edges and record Euler-tour `tin`/
  `tout`; then "is `b` an ancestor of `a`" is one interval
  containment test. Same preprocessing budget, no lifting table.
- **Transfers to** LC 2836 and to any "pointer chasing with repeated
  queries" problem — the linked-list cycle family (LC 142) is the
  same rho picture with `n = 1` start node.
