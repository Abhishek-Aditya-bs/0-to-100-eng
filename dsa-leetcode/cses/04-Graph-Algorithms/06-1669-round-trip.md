# 06. Round Trip

> **CSES 1669** · [Task page](https://cses.fi/problemset/task/1669)
> **Difficulty** ★★★★☆ · **Pattern** Undirected cycle via DFS back edge
> **LeetCode cousin** Redundant Connection (LC 684) — also "find the
> edge that closes a cycle", but LC wants the edge, not the cycle
> **Harness** FastIO required

---

## 1. The problem

Byteland has `n` cities and `m` two-way roads. Find a round trip: start
at some city, visit **two or more other** cities, and return to the
start, with every intermediate city distinct. Print the route.

**Input.** Two integers `n` and `m`, then `m` lines with `a` and `b`.
Every road joins two different cities, and no pair of cities has two
roads between them.

**Output.** `k`, the number of cities on the route, then the `k` cities
in visit order — the start city appears as both the first and the last
of those `k`. Any valid round trip is accepted, or `IMPOSSIBLE`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |

**Example.**

```
Input
5 6
1 3
1 2
5 3
1 5
2 4
4 5

Output
4
3 5 1 3
```

Roads `3–5`, `5–1` and `1–3` all exist, so those three cities form a
triangle. `k = 4` because the start city `3` is printed twice — three
distinct cities, four printed numbers.

---

## 2. What is really being asked

**Find any cycle in an undirected graph, and print its vertices.** The
"two or more other cities" wording sounds like a length constraint, but
the input guarantees remove it: no self-loops and no parallel edges
means every cycle in this graph already has at least three distinct
vertices. So: find *a* cycle, print it.

**The tool is DFS, and specifically the back edge.** Run a depth-first
search. Every non-tree edge in an undirected DFS points to an
**ancestor** of the current vertex — undirected DFS has no cross edges.
So the instant you see an edge from `u` to an already-open vertex `v`
that is not `u`'s parent, the tree path `u → … → v` plus that edge is
a cycle, and the parent pointers hand it to you for free.

**BFS is the wrong tool here even though it detects cycles.** BFS also
finds a non-tree edge, but its two endpoints can sit in different
branches, so the cycle is `path(u→root) + path(v→root)` minus the
shared part — you need their lowest common ancestor to cut it. DFS's
back edge lands on a direct ancestor, so reconstruction is one walk up
the parent chain. Detection is equally easy; *reconstruction* is what
picks the algorithm.

---

## 3. Brute force

**The idea you would actually propose first:** for each road `a–b`,
delete it and ask whether `a` can still reach `b`. If it can, that
alternate path plus the deleted road is a cycle — print it and stop.

**Cost.** Time `O(m · (n + m))`, space `O(n + m)`.

```
m = 2·10⁵, one BFS = n + 2m = 5·10⁵ steps
total = 2·10⁵ × 5·10⁵ = 10¹¹ operations
Java ≈ 10⁸ ops/s  ⇒  ~1000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** each of two hundred thousand roads triggers its own
half-million-step traversal, which is a thousand seconds against a
one-second limit.

- `n + 2m` — one traversal, each vertex popped once and each road
  scanned from both endpoints

**Why one DFS replaces all `m` of them.** A single DFS already
classifies every edge as tree or back. The tree edges are exactly the
ones whose removal disconnects their endpoints; the back edges are
exactly the ones that close a cycle. You do not need to test roads one
at a time — one pass labels all of them, `O(n + m)` total.

---

## 4. Optimal approach

Grow a DFS tree. Colour a vertex **grey** while it is on the current
root-to-here path and **black** once fully explored. A grey neighbour
that is not your parent is an ancestor, and you have closed a cycle.

```
   DFS from 1, tree edges solid, back edge dashed

        1                      grey stack when the back
        │                      edge fires:  1 → 5 → 4 → 2
        5        par[5]=1
        │                      at u = 2 we scan the road
        4        par[4]=5      2–1 and find city 1 GREY
        │                      and 1 ≠ par[2] = 4
        2        par[2]=4
        ╎                      walk par upward from 2
        ╎ back edge 2–1        until we hit 1:
        └╌╌╌╌► 1               2, 4, 5, 1   then repeat 2

   route printed: k = 5,  "2 4 5 1 2"
```

That is a different round trip from the sample's `3 5 1 3`, and both
are accepted — the checker verifies the property, not the string.

**The steps.**

1. Build flat `head`/`nxt`/`to` adjacency, two entries per road.
2. For each uncoloured start `s`, run an **iterative** DFS carrying a
   per-vertex edge cursor `it[u]`, so a vertex resumes where it left
   off instead of rescanning its road list.
3. Look at `u = stack[top-1]`. If `it[u] == -1`, colour `u` black and
   pop. Otherwise take the next neighbour `v` and advance `it[u]`.
4. If `v == par[u]`, skip it — that is the road you arrived on, and it
   is unique because parallel roads are forbidden.
5. If `v` is grey, you have the cycle: walk `par` from `u` up to `v`,
   collecting vertices, then append `u` again. Print and stop.
6. If `v` is uncoloured, set `par[v] = u`, colour it grey, push it.

**Invariant.** The grey vertices are exactly the vertices on the
current root-to-`u` path in the DFS tree, in stack order. So a grey
`v ≠ par[u]` is a proper ancestor of `u`, and the parent chain from `u`
reaches it without ever leaving that path — which is why the collected
vertices are automatically distinct.

**Why the edge cursor matters.** Without `it[]`, resuming a vertex
means rescanning its whole road list, and a star-shaped vertex of
degree `2·10⁵` gets rescanned once per child: `O(m²)`. The cursor makes
each road entry consumed exactly once, restoring `O(n + m)`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();

        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[2 * m];
        int[] to = new int[2 * m];
        int ec = 0;
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[ec] = b; nxt[ec] = head[a]; head[a] = ec++;
            to[ec] = a; nxt[ec] = head[b]; head[b] = ec++;
        }

        byte[] col = new byte[n + 1];   // 0 white, 1 grey, 2 black
        int[] par = new int[n + 1];
        int[] it = new int[n + 1];      // resumable edge cursor
        int[] stack = new int[n + 1];

        for (int s = 1; s <= n; s++) {
            if (col[s] != 0) continue;
            int top = 0;
            col[s] = 1; par[s] = 0; it[s] = head[s];
            stack[top++] = s;
            while (top > 0) {
                int u = stack[top - 1];
                int e = it[u];
                if (e == -1) { col[u] = 2; top--; continue; }
                it[u] = nxt[e];
                int v = to[e];
                if (v == par[u]) continue;   // the road we came on
                if (col[v] == 1) {           // back edge ⇒ cycle
                    int len = 1;
                    for (int x = u; x != v; x = par[x]) len++;
                    int[] cyc = new int[len + 1];
                    int x = u;
                    for (int i = 0; i < len; i++) {
                        cyc[i] = x;
                        x = par[x];
                    }
                    cyc[len] = u;            // close the trip
                    io.println(len + 1);
                    for (int i = 0; i <= len; i++) {
                        if (i > 0) io.print(" ");
                        io.print(cyc[i]);
                    }
                    io.println();
                    io.flush();
                    return;
                }
                if (col[v] == 0) {
                    col[v] = 1; par[v] = u; it[v] = head[v];
                    stack[top++] = v;
                }
            }
        }
        io.println("IMPOSSIBLE");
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

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }
        void println()         { sb.append('\n'); }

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
| Delete each road, re-BFS | `O(m(n+m))` | `O(n+m)` | ~1000 s — TLE |
| DFS without edge cursor | `O(m²)` | `O(n+m)` | ~400 s — TLE |
| Iterative DFS + cursor | `O(n+m)` | `O(n+m)` | ~0.15 s — AC |

Memory: two `int[4·10⁵]` edge arrays plus four `int[10⁵]`, about 5 MB.

---

## 7. Gotchas

- **Recursive DFS overflows, and this is the file where it hurts
  most.** A path graph on `10⁵` cities nests `10⁵` frames; the default
  ~512 kB stack holds roughly `10⁴`. Use the iterative form above —
  the `it[]` cursor is precisely the "where was I in the loop" state
  that the JVM frame would have held. The `1 << 26` stack thread
  (toolkit §4.3, Fix A) is the alternative if you prefer the recursive
  shape, but then you must still keep `par[]` for reconstruction.
- **Skip the parent edge, and only because parallel roads are
  banned.** If two roads could join the same pair, `u–v` and `v–u` are
  a legitimate 2-cycle and the `v == par[u]` skip would wrongly
  discard it. This problem forbids them, so the plain skip is correct
  — but say that out loud rather than assuming it.
- **`k` counts printed cities, including the repeated start.** A
  triangle prints `4`, not `3`. Printing the distinct count fails every
  test.
- **Do not reset `it[u]` on re-entry.** Recomputing `it[u] = head[u]`
  each time `u` reaches the stack top turns the search quadratic on a
  high-degree vertex — the `O(m²)` row in the table above.
- **A forest is valid input** and must print `IMPOSSIBLE`. `m ≥ 1`
  guarantees a road exists, not a cycle.

---

## 8. Interview angle

- **The probe is "why is a non-tree edge in an undirected DFS always a
  back edge?"** Because if `v` were finished and unrelated, `v`'s own
  scan would have crossed the same road while `u` was still open and
  reported the cycle then. That argument is the whole reason
  reconstruction is a single parent walk.
- **The follow-up is the directed version** (CSES Round Trip II): there
  a non-tree edge to a *black* vertex is a cross edge and closes
  nothing; only an edge to a grey vertex is a real cycle. The
  white/grey/black colouring is the same, and the distinction is the
  point of the follow-up.
- **The second follow-up is "find the shortest cycle"** — girth — which
  DFS cannot do. The answer is a BFS from every vertex, `O(n·(n+m))`,
  and knowing that no linear algorithm is known is worth saying.
- **Transfers to:** LC 684 Redundant Connection, LC 261 Graph Valid
  Tree, LC 207 Course Schedule (the directed cousin).
