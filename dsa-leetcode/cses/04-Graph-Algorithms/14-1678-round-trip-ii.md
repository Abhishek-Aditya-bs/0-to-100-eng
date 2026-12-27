# 14. Round Trip II

> **CSES 1678** · [Task page](https://cses.fi/problemset/task/1678)
> **Difficulty** ★★★☆☆ · **Pattern** Directed cycle via DFS colours
> **LeetCode cousin** Course Schedule (LC 207) — the same three-colour
> DFS, except LC only asks *whether* a cycle exists
> **Harness** FastIO required

---

## 1. The problem

There are `n` cities and `m` one-way flights. Design a round trip that
starts in some city, passes through one or more *other* cities, and
returns to the start, visiting no city twice along the way.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a one-way
flight from `a` to `b`.

**Output.** First print `k`, the number of cities on the route, then
the cities in visiting order. The start city appears twice, first and
last, and is counted twice in `k`. If no round trip exists, print
`IMPOSSIBLE`. Any valid round trip is accepted.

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
4 5
1 3
2 1
2 4
3 2
3 4

Output
4
2 1 3 2
```

`2 → 1 → 3 → 2` uses three real flights and lists four numbers because
city `2` is printed at both ends. The code below prints the same cycle
rotated — `1 3 2 1` — which the judge accepts.

---

## 2. What is really being asked

**Find any directed cycle and hand back the node list.** That is the
whole task. "No city twice" is automatic — a cycle sliced out of a DFS
stack is simple by construction.

**Directed changes the tool.** In the undirected Round Trip, any edge
back to a visited node that is not your parent closes a cycle.
Directed graphs also have edges into already-finished subtrees, which
close nothing, so "visited" is too coarse: you must know whether the
target is *still on the current path*.

**That is what the three colours encode.** White untouched, grey on
the current path, black finished. An edge into grey is a back edge and
a cycle; an edge into black is neither.

---

## 3. Brute force

**The honest first idea: try every city as the start.** From city `s`
BFS forward and ask whether `s` is reachable again; if so, rebuild the
route from parents. Time `O(n·(n+m))`, space `O(n+m)`.

```
n · (n + m) = 10⁵ × (10⁵ + 2·10⁵) = 3 × 10¹⁰
Java ≈ 10⁸ simple ops/s  ⇒  ~300 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** one linear sweep per city is three hundred seconds; you
are allowed one.

- `n + m` — the cost of a single BFS over the whole graph
- `n` — the number of candidate starting cities

**The fix is to stop asking the question `n` times.** A single DFS
already knows, at every moment, which cities are on the path behind
it. The cycle is sitting in that stack — you only have to notice it.

---

## 4. Optimal approach

One DFS over the whole graph, three colours, and the grey nodes kept
in an explicit array that doubles as the answer.

```
  white ──push──► grey ──all edges done──► black

  grey stack:  [ s … v ── a ── b ── u ]
                     ▲                │
                     └────────────────┘
                     u ──► v is a BACK EDGE

  answer = v a b u v          (k = 5 numbers here)
```

**Read it as:** when the current node `u` finds an edge into a node `v`
that is still grey, everything on the stack from `v` to `u` is a path,
and the edge `u → v` closes it into a cycle.

- grey — pushed, not yet finished; exactly "on the current path"
- black — finished; an edge into black closes nothing, because that
  subtree was fully explored and popped before `u` was reached

**Steps.**

1. Build a CSR adjacency. Keep `it[v]`, a cursor into `v`'s edge list.
2. For each white `s`, push it and run the loop below until the stack
   empties.
3. Look at the top node `u`. If it has an unused edge, take it and
   advance `it[u]`.
4. If the target `v` is white, colour it grey and push it. If `v` is
   grey, print `stk[depth[v] … top−1]` followed by `v` and stop.
5. If `u` has no edges left, colour it black and pop it.
6. If every node turns black, print `IMPOSSIBLE`.

**Invariant.** The array `stk[0 … top−1]` is always a simple directed
path, and `depth[v]` is `v`'s index in it while `v` is grey.

**Recursion is the real hazard, not the algorithm.** At `n = 10⁵` a
recursive DFS on a path-shaped graph is `10⁵` nested frames against a
default `~512 kB` JVM stack — a `StackOverflowError`, which CSES
reports as a runtime error. This file uses the toolkit's Fix B, an
explicit `int[]` stack with a per-node edge cursor, because its cost
is visible and it is judge-independent. The toolkit's Fix A — running
`solve` on `new Thread(null, Main::solve, "main", 1 << 26)` — also
works and is the right shortcut when a recursive shape is genuinely
clearer. It is not clearer here: the cursor array *is* the answer
buffer.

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
        int[] st = new int[n + 1];
        int kept = 0;
        for (int i = 0; i < m; i++) {
            int a = io.nextInt() - 1, b = io.nextInt() - 1;
            if (a == b) continue;      // no "other" city visited
            ea[kept] = a;
            eb[kept] = b;
            kept++;
            st[a + 1]++;
        }
        for (int v = 0; v < n; v++) st[v + 1] += st[v];
        int[] pos = Arrays.copyOf(st, n + 1);
        int[] to = new int[kept];
        for (int i = 0; i < kept; i++) to[pos[ea[i]]++] = eb[i];

        byte[] color = new byte[n];    // 0 white, 1 grey, 2 black
        int[] it = new int[n];         // cursor into each edge list
        int[] stk = new int[n + 1];    // the grey path
        int[] depth = new int[n];      // index of v inside stk
        int top = 0;

        for (int s = 0; s < n; s++) {
            if (color[s] != 0) continue;
            color[s] = 1;
            it[s] = st[s];
            depth[s] = top;
            stk[top++] = s;
            while (top > 0) {
                int u = stk[top - 1];
                if (it[u] < st[u + 1]) {
                    int v = to[it[u]++];
                    if (color[v] == 0) {
                        color[v] = 1;
                        it[v] = st[v];
                        depth[v] = top;
                        stk[top++] = v;
                    } else if (color[v] == 1) {
                        StringBuilder line = new StringBuilder();
                        for (int i = depth[v]; i < top; i++) {
                            line.append(stk[i] + 1).append(' ');
                        }
                        line.append(v + 1);
                        io.println(top - depth[v] + 1);
                        io.println(line);
                        io.flush();
                        return;        // any cycle will do
                    }
                } else {
                    color[u] = 2;      // finished: cannot close
                    top--;
                }
            }
        }
        io.println("IMPOSSIBLE");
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
| BFS from every city | `O(n·(n+m))` | `O(n+m)` | ~300 s — TLE |
| One three-colour DFS | `O(n+m)` | `O(n+m)` | `3·10⁵` — AC |

Memory: five `int[10⁵]`-ish arrays plus `to[2·10⁵]` — about 3 MB.

---

## 7. Gotchas

- **Never recurse here.** `n = 10⁵` on a path graph overflows the
  default `512 kB` stack. Use the explicit `int[]` stack above, or the
  toolkit's `1 << 26` thread — but choose deliberately, and say which.
- **The per-node cursor `it[]` is what keeps it linear.** Re-scanning
  a node's edge list each time it returns to the stack top makes the
  DFS quadratic on a star-shaped graph.
- **Grey, not "visited".** An edge into a *black* node is a forward or
  cross edge and closes nothing. Treating black as a hit reports
  cycles that do not exist — and still passes the sample.
- **`k` counts the repeated start.** The sample route has three
  flights and prints `4`; printing `3` is Wrong Answer.
- **Self-loops are excluded by the statement,** which demands "one or
  more other cities", so `a == b` edges are dropped on read — two
  lines that remove the only ambiguity in the output format.

---

## 8. Interview angle

- **The probe is "why isn't *visited* enough?"** Directed graphs have
  cross edges. Saying which colour means which kind of edge separates
  a memorised DFS from an understood one.
- **The follow-up is always "now give me the cycle."** Keep the grey
  path in an array and slice it; a `parent[]` chain also works but
  needs a reversal.
- **Second follow-up: all cycles, not one.** That is Tarjan's SCC —
  the same DFS skeleton plus a low-link value.
- **Transfers to** LC 207 / 210 (Course Schedule I and II) and to
  deadlock detection in a wait-for graph, which is the same algorithm
  wearing an operating-systems costume.
