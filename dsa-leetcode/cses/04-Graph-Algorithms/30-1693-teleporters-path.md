# 30. Teleporters Path

> **CSES 1693** · [Task page](https://cses.fi/problemset/task/1693)
> **Difficulty** ★★★★☆ · **Pattern** Directed Eulerian path, Hierholzer
> **LeetCode cousin** LC 332 Reconstruct Itinerary — the same
> Hierholzer walk, with a lexicographic tie-break bolted on
> **Harness** FastIO required

---

## 1. The problem

A game has `n` levels joined by `m` one-way teleporters. You win by
travelling from level `1` to level `n` using **every teleporter
exactly once**. Levels may be revisited freely — it is the *edges*
that must not repeat. Print such a route, or say it is impossible.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a one-way
teleporter from level `a` to level `b`.

**Output.** `m + 1` integers: the levels in visiting order. If no such
route exists, print `IMPOSSIBLE`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a,b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
5 6
1 2
1 3
2 4
2 5
3 1
4 2

Output
1 3 1 2 4 2 5
```

Seven levels printed for six teleporters, and every teleporter appears
once: `1→3`, `3→1`, `1→2`, `2→4`, `4→2`, `2→5`. Level `1` and level
`2` are each visited twice — that is allowed.

---

## 2. What is really being asked

**This is a directed Eulerian path, nothing else.** "Use every
teleporter exactly once" is the definition of an Euler trail. The word
"path" in the title is a lie in the graph-theory sense: it is a
*walk*, because vertices repeat. Once you name it, the whole problem
becomes two mechanical steps — a degree test, then Hierholzer.

**The degree test is the entire feasibility question.** Walk along the
route and count: every time you enter a level you must leave it again,
except at the two endpoints. So every level other than `1` and `n`
needs `indeg = outdeg`; level `1` needs one extra outgoing edge; level
`n` needs one extra incoming edge.

**Connectivity is the trap the degree test misses.** Two disjoint
balanced cycles both pass every local degree check and still have no
single route through them. You do not need a separate union-find pass:
run Hierholzer and count how many levels it emits. Fewer than `m + 1`
means edges were stranded somewhere you could not reach.

**Why Hierholzer and not plain DFS.** A greedy DFS that just walks
forward can strand itself: from level `1` above, taking `1→2` first
and then wandering into `5` leaves `1→3` and `3→1` orphaned.
Hierholzer fixes this by *never discarding a stuck vertex* — it parks
it on the output and resumes from the vertex below it on the stack.

---

## 3. Brute force

**The honest first idea: backtracking over edges.** Stand on level
`1`, try each unused outgoing teleporter, recurse, undo on failure.
Stop when all `m` edges are used and you are standing on level `n`. It
is obviously correct and it fits in fifteen lines.

**Cost.** Time `O(m!)` in the worst case, space `O(m)`.

```
m = 2·10⁵  ⇒  branching search over 2·10⁵ edges
even m = 20 gives 20! ≈ 2.4·10¹⁸ orderings
Java does ~10⁸ simple ops/s  ⇒  ~760 years  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the search space is orderings of edges, which is
factorial, so the algorithm dies at `m ≈ 15` and the real bound is
`2·10⁵`.

- `m!` — permutations of the edge set, the size of the backtracking
  tree when every edge is reachable from every other

**The near-miss worth naming.** A greedy single-pass DFS that takes
any unused edge and never backtracks is `O(n + m)` and *almost* works.
It fails on the sample: leave `1` by `1→2`, finish at `5`, and the
cycle `1→3→1` is never touched. Hierholzer is exactly that greedy walk
plus a stack that lets a stranded cycle be spliced back in.

---

## 4. Optimal approach

Hierholzer's algorithm, run **iteratively** on an explicit `int[]`
stack. Keep a per-level cursor `it[u]` into the CSR adjacency; an edge
is consumed the moment the cursor steps past it, so no `visited[]`
array over edges is needed.

```
out-edges:  1 → 2, 3    2 → 4, 5    3 → 1    4 → 2

stack             action                  output so far
[1]               walk 1→2                -
[1,2]             walk 2→4                -
[1,2,4]           walk 4→2                -
[1,2,4,2]         walk 2→5                -
[1,2,4,2,5]       5 stuck → pop           5
[1,2,4,2]         2 stuck → pop           5 2
[1,2,4]           4 stuck → pop           5 2 4
[1,2]             2 stuck → pop           5 2 4 2
[1]               walk 1→3                5 2 4 2
[1,3]             walk 3→1                5 2 4 2
[1,3,1]           1 stuck → pop           5 2 4 2 1
[1,3]             3 stuck → pop           5 2 4 2 1 3
[1]               1 stuck → pop           5 2 4 2 1 3 1

reverse  ⇒  1 3 1 2 4 2 5
```

**Read it as:** walk forward while you can; when a level has no unused
outgoing teleporter, it can only be the *end* of whatever remains, so
emit it and back up one step. Reversing the emission order gives the
route in travel order.

- `it[u]` — cursor into `u`'s slice of the CSR array; `it[u] ==
  beg[u+1]` means "`u` is stuck"
- the stack holds the current partial walk, deepest level on top

**Steps.**

1. Read edges into `ea[]`, `eb[]`, counting `outdeg` and `indeg`.
2. Degree test: `outdeg[1] − indeg[1] = 1`, `indeg[n] − outdeg[n] =
   1`, and `indeg[v] = outdeg[v]` for every other `v`. Any failure →
   `IMPOSSIBLE` immediately.
3. Prefix-sum `outdeg` into `beg[]`, fill the flat `adj[]` — CSR, no
   `ArrayList<Integer>` (trap 6 in 00-Java-Toolkit.md).
4. Push `1`. While the stack is non-empty: look at the top `u`; if
   `it[u]` has an unused edge, push its head and advance the cursor;
   otherwise pop `u` into the output buffer.
5. If the output holds fewer than `m + 1` levels, some teleporter was
   unreachable → `IMPOSSIBLE`. Else print it reversed.

**Invariant.** The stack always spells a valid walk from level `1` to
the level on top, using only teleporters not yet emitted, and the
output buffer read backwards is always a valid walk from the stack
top to level `n`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] beg = new int[n + 2];
        int[] indeg = new int[n + 1];

        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            beg[a + 1]++;            // outdeg, as a CSR bucket
            indeg[b]++;
        }

        // Euler-path degree test: 1 is source, n is sink.
        // beg[v + 1] still holds outdeg[v] at this point.
        boolean ok = beg[2] - indeg[1] == 1
                && indeg[n] - beg[n + 1] == 1;
        for (int v = 2; v < n && ok; v++)
            if (indeg[v] != beg[v + 1]) ok = false;
        if (!ok) { io.println("IMPOSSIBLE"); io.flush(); return; }

        for (int v = 1; v <= n; v++) beg[v + 1] += beg[v];
        int[] adj = new int[m];
        int[] it = new int[n + 2];
        System.arraycopy(beg, 0, it, 0, n + 2);
        for (int i = 0; i < m; i++) adj[it[ea[i]]++] = eb[i];
        System.arraycopy(beg, 0, it, 0, n + 2);  // reset cursors

        int[] stack = new int[m + 2];
        int[] out = new int[m + 1];
        int top = 0, len = 0;
        stack[top++] = 1;
        while (top > 0) {            // Hierholzer, no recursion
            int u = stack[top - 1];
            if (it[u] < beg[u + 1]) stack[top++] = adj[it[u]++];
            else { out[len++] = u; top--; }   // stuck: park it
        }

        if (len != m + 1) {          // edges stranded elsewhere
            io.println("IMPOSSIBLE");
            io.flush();
            return;
        }

        StringBuilder line = new StringBuilder();
        for (int i = len - 1; i >= 0; i--) {
            line.append(out[i]);
            if (i > 0) line.append(' ');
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

| Approach | Time | Space | Verdict at max m |
|---|---|---|---|
| Backtrack over edge orders | `O(m!)` | `O(m)` | dead past `m ≈ 15` |
| Greedy DFS, no stack splice | `O(n+m)` | `O(n+m)` | wrong answer |
| Recursive Hierholzer | `O(n+m)` | `O(m)` stack | StackOverflowError |
| Iterative Hierholzer | `O(n+m)` | `O(n+m)` | `3·10⁵` steps — AC |

`n + m = 10⁵ + 2·10⁵ = 3·10⁵` array touches, plus one output line of
`2·10⁵` numbers built in a single `StringBuilder`.

---

## 7. Gotchas

- **Recursion is not an option here, and this is the specific reason.**
  Recursive Hierholzer recurses once per *edge*, not per vertex, so
  the anti-test is a single directed path `1→2→…→10⁵` with
  `m = 2·10⁵`: that is `2·10⁵` nested frames against the JVM's ~512 kB
  default stack, which gives out near `10⁴`. Use the explicit `int[]`
  stack above (Fix B, 00-Java-Toolkit.md §4.3). The `1 << 26` thread
  would also survive, but there is no clarity gained by recursing here.
- **Advance the cursor, never mark edges visited.** `it[u]++` consumes
  the edge. Re-scanning `u`'s slice for an unused edge turns the whole
  algorithm into `O(m²)` — `4·10¹⁰` on the max test.
- **The degree test alone is not sufficiency.** Two vertex-disjoint
  balanced cycles pass every degree check. The `len != m + 1` guard is
  the connectivity proof, and dropping it is the most common wrong
  answer on this task.
- **Reverse the output.** Hierholzer emits the route backwards. The
  reversed order happens to start at `1` and end at `n` precisely
  because of the degree test — if you skipped the test, the reversal
  can start somewhere else entirely.
- **`IMPOSSIBLE` is exact.** Uppercase, alone on its line, nothing
  else printed before it.
- **One `StringBuilder`, one flush.** `2·10⁵` calls to `println`
  inside the print loop is trap 2 and costs more than the algorithm.

---

## 8. Interview angle

- **The probe is the feasibility condition, stated before any code.**
  "Every interior vertex balanced, source one out-heavy, sink one
  in-heavy, and all edges in one weakly connected component." Say the
  connectivity clause out loud — candidates who only say the degree
  condition get handed two disjoint triangles.
- **Expect "what changes for an undirected graph?"** Degrees become
  "exactly zero or exactly two odd-degree vertices", and the code
  needs a used-edge flag per undirected edge (pair up `e` and `e^1`)
  because each edge now sits in two adjacency slices.
- **Expect "what changes for a circuit instead of a path?"** All
  degrees balanced, start anywhere with an outgoing edge. The
  traversal code is identical — only the precondition moves.
- **Transfers to** LC 332 Reconstruct Itinerary (same algorithm with a
  sorted adjacency so ties break lexicographically) and LC 753
  Cracking the Safe, which is an Euler circuit on a de Bruijn graph
  wearing a very convincing disguise.
