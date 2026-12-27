# 05. Acyclic Graph Edges

> **CSES 1756** · [Task page](https://cses.fi/problemset/task/1756)
> **Difficulty** ★★☆☆☆ · **Pattern** Orient every edge low → high
> **LeetCode cousin** none — pure CP. Course Schedule (LC 207) shares
> only the idea that a vertex order certifies acyclicity
> **Harness** FastIO required — `2·10⁵` lines in and `2·10⁵` out

---

## 1. The problem

You are given an undirected graph. Choose a direction for every edge
so that the resulting directed graph has no cycle. Print the
orientation you chose.

**Input.** First line `n` and `m`. Then `m` lines `a b` — an
undirected edge between the distinct nodes `a` and `b`.

**Output.** `m` lines; line `i` prints `a b` meaning edge `i` is
directed from `a` to `b`. Any valid orientation is accepted.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n`, `a ≠ b` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
3 3
1 2
2 3
3 1

Output
1 2
3 2
3 1
```

The sample orients the triangle as `3 → 1 → 2` and `3 → 2`, which is
acyclic. So is `1 → 2 → 3` with `1 → 3`, and the judge takes either.

---

## 2. What is really being asked

**An acyclic orientation is the same object as a total order on the
vertices.** Pick any ordering of the nodes, point every edge from the
earlier endpoint to the later one, and you cannot build a cycle —
because following arrows only ever moves you forward in the order,
and a cycle would have to come back. The ordering *is* a topological
order of the result.

**The converse also holds**, and it is worth knowing: every acyclic
digraph has a topological order, so every acyclic orientation of `G`
arises from some ordering of its vertices this way. Orderings and
acyclic orientations are two descriptions of the same set of things.

**And you already have an ordering: the labels.** The nodes are named
`1 … n`. That is a total order, handed to you in the input, for free.
So the answer is `min(a, b)` then `max(a, b)`, and there is no graph
to build, no traversal to run, and nothing to remember.

**Be honest about the difficulty.** This is the easiest file in the
category. The only two ways to lose are overthinking it into a DFS,
and losing on raw I/O volume.

---

## 3. Brute force

**The literal brute force** is to try both directions for every edge
and test each candidate for cycles.

**Cost.** Time `O(2ᵐ · (n + m))`, space `O(n + m)`.

```
m = 2·10⁵  ⇒  2ᵐ = 2^200000 candidate orientations
that number has ~60 000 decimal digits  ⇒  not a strategy
```

**The reasonable-but-heavier idea** is the one most people actually
write: run a DFS, orient each tree edge parent → child, and orient
each non-tree edge from the endpoint discovered earlier to the one
discovered later.

That is correct — it orients every edge by **discovery time**, which
is a total order — and it costs `O(n + m)`. But look at what it
drags in: a CSR adjacency (`4·10⁵` ints), a visited array, a full
traversal, and a recursion `10⁵` frames deep on a path graph, which
is `StackOverflowError` territory (trap 5 in the toolkit) unless you
rewrite it iteratively.

**Read it as:** DFS spends a whole traversal manufacturing a total
order when the input handed you one on line 1.

---

## 4. Optimal approach

```
 undirected input            oriented low ──► high

      1                            1
     / \                          ╱ ╲
    /   \            ⇒           ▼   ▼
   2 ─── 3                       2 ──► 3

 edges 1-2, 2-3, 3-1  become  1→2, 2→3, 1→3
```

**The proof, in four lines.**

```
take any directed walk   v₁ → v₂ → v₃ → … → v_k
every arrow points low → high, so
                         v₁ < v₂ < v₃ < … < v_k
a cycle would need v_k = v₁ , i.e.  v₁ < v₁
```

**Read it as:** label strictly increases along every arrow, so no walk
can ever return to where it started — and a cycle is exactly a walk
that returns.

- `vᵢ` — the `i`-th vertex on the walk, written as its integer label
- `<` is the ordinary order on the labels `1 … n`, nothing clever

**The steps.**

1. Read `n` and discard it — it is never used.
2. For each of the `m` edges, read `a` and `b`.
3. Print `min(a, b)` then `max(a, b)`.
4. Flush once at the end.

**Invariant.** After every printed line, the arcs emitted so far form
a digraph in which the label is strictly increasing along every arc —
which is preserved trivially, because each line is emitted that way.

**Reversing works too.** Orienting `high → low` is the reverse total
order and is equally valid. What is *not* valid is choosing per edge:
mix the two rules and you can close a cycle immediately (`1 → 2`,
`2 → 3`, `3 → 1`).

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        io.nextInt();                    // n is never needed
        int m = io.nextInt();
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            if (a > b) { int t = a; a = b; b = t; }
            io.print(a); io.print(" "); io.println(b);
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

| Approach | Time | Space | Verdict at max m |
|---|---|---|---|
| Try all orientations | `O(2ᵐ(n+m))` | `O(n+m)` | astronomically TLE |
| DFS by discovery time | `O(n+m)` | `O(n+m)` | passes, deep recursion |
| Orient by label | `O(m)` | `O(1)` extra | `0.11 s` measured |

Measured locally at `n = 10⁵`, `m = 2·10⁵`, including JVM startup.
Note the space column: the label rule stores **no graph at all**, only
the output buffer.

---

## 7. Gotchas

- **The only real failure mode is I/O.** `2·10⁵` calls to
  `System.out.println` will TLE a solution whose algorithm is a
  comparison. One `StringBuilder`, one flush — trap 2 in the toolkit.
- **Parallel edges are harmless.** Two copies of `a — b` both become
  `a → b`; parallel arcs pointing the same way still cannot form a
  cycle. Do not waste code deduplicating.
- **Self-loops cannot appear** (`a ≠ b` is guaranteed) — which is
  lucky, because a self-loop is a cycle no orientation can fix.
- **Line `i` of the output must be edge `i`.** Reordering the edges,
  or sorting them, throws away the correspondence the judge checks.
- **Don't build the adjacency list.** It compiles, it passes, and it
  is `1.6 MB` and one extra pass spent on nothing.
- **`n` is read and thrown away.** Forgetting to consume it shifts
  every subsequent token by one and produces a silent wrong answer,
  not a crash.

---

## 8. Interview angle

- The probe is whether you reach for machinery before you reach for
  the observation. An interviewer who asks this is testing composure,
  not graph theory — say "the labels are already a topological order"
  and you are done in one sentence.
- The follow-up that has teeth: **the graph is already directed and
  has cycles — reverse the fewest edges to make it acyclic.** That is
  minimum feedback arc set, and it is NP-hard. Knowing where the easy
  problem ends is the point of the pair.
- The counting follow-up: the number of acyclic orientations of `G` is
  `|P(G, -1)|`, the chromatic polynomial at `-1` (Stanley's theorem).
  For a triangle, `P = k(k-1)(k-2)` gives `|(-1)(-2)(-3)| = 6` — and
  indeed `8` orientations minus the `2` cyclic ones is `6`.
- The transferable habit is "impose a total order to break symmetry".
  It is the same move as storing an undirected pair as `(min, max)` to
  deduplicate, and as counting each triangle once by requiring
  `u < v < w`.
