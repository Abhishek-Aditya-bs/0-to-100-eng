# 28. Mail Delivery

> **CSES 1691** · [Task page](https://cses.fi/problemset/task/1691)
> **Difficulty** ★★★★☆ · **Pattern** Hierholzer Eulerian circuit
> **LeetCode cousin** Reconstruct Itinerary (LC 332) — the same
> Hierholzer splice, on a directed graph with a lexicographic tie-break
> **Harness** FastIO required

---

## 1. The problem

A postal worker starts at crossing `1`, must walk along **every street
exactly once**, and must finish back at crossing `1`. The city has `n`
crossings and `m` two-way streets. Print such a route, or report that
none exists.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a two-way
street between crossings `a` and `b`.

**Output.** All crossings on the route, in visit order, on one line.
If no route exists, print `IMPOSSIBLE`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
6 8
1 2
1 3
2 3
2 4
2 6
3 5
3 6
4 5

Output
1 2 6 3 2 4 5 3 1
```

Nine crossings for eight streets — every street is walked once and the
route closes at `1`. The code below prints `1 2 3 5 4 2 6 3 1`, a
different but equally legal route; CSES judges this task with a
checker, so any valid circuit scores.

---

## 2. What is really being asked

**This is an Eulerian circuit, stated without the word.** "Every edge
exactly once, returning to the start" is the definition. The vertices
may be revisited freely — the constraint is on *streets*, not on
crossings, which is what separates this from a Hamiltonian problem
(and from NP-hardness).

**Two conditions decide existence, and both are cheap.** An undirected
graph has an Eulerian circuit iff every vertex has **even degree** and
all edges lie in a **single connected component**. Even degree is a
one-pass parity check. Connectivity falls out of the construction
itself — if the walk ends short, the edges were not all reachable.

**Why even degree is forced.** Each time the route enters a crossing it
must leave again, consuming two distinct streets. Over the whole route
the streets at each crossing pair up perfectly, so the degree is even.
The start crossing is no exception: the route leaves it once at the
beginning and enters it once at the end.

**The hard part is not the test, it is the construction.** Knowing a
circuit exists is easy; producing one without getting stranded is
where Hierholzer earns its name.

---

## 3. Brute force

**The honest first idea: walk greedily and backtrack.** From crossing
`1`, pick any unused street, walk it, repeat. When you get stuck
before using all `m` streets, undo the last choice and try a different
one.

**Cost.** Time exponential in the worst case, space `O(m)`.

```
choices at a crossing of degree d  ⇒  up to d branches
m = 8   ⇒  a few thousand explored walks, fine
m = 30  ⇒  already billions of partial walks
m = 2·10⁵  ⇒  not bounded by any polynomial  ⇒  hopeless
```

**Read it as:** backtracking explores orderings of streets, and the
number of orderings is factorial-flavoured, not polynomial.

- `d` — the degree of the crossing you are standing on
- "stuck" — no unused street at the current crossing

**The textbook middle answer is Fleury's algorithm.** Walk greedily,
but never take a bridge unless it is the only street left. That rule
provably never strands you — and it costs a bridge recomputation per
step:

```
bridges once  = O(n + m) = 3·10⁵
m steps       = 2·10⁵ × 3·10⁵ = 6 × 10¹⁰ ops
Java does ~10⁸ simple ops/s  ⇒  ~600 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** Fleury is correct and famous and far too slow — it
pays a full graph scan to make each of `m` decisions.

- "bridge" — an edge whose removal disconnects the graph
- the factor `m` — one bridge scan per street walked

**Hierholzer's move is to stop avoiding the problem.** Let the walk get
stuck. The stranded prefix is still useful — you splice the rest into
it later, which costs nothing extra.

---

## 4. Optimal approach

Walk until stuck. Emit the stuck vertex and back off one step. Vertices
that still have unused streets get another turn, and their sub-tours
splice into the route at exactly the right place.

```
  greedy alone can strand you
      1 ─ 2 ─ 3 ─ 1   stuck at 1,
      streets 2-4  2-6  3-5  3-6  4-5  still unwalked

  Hierholzer never backtracks — it emits and splices
      stack  1 2 3 1     1 has no unused street
             emit 1, pop                 circuit  1
      stack  1 2 3       3 still has 3-5
             walk 3 5 4 2 6 3            stuck again
             emit 3, 6, 2, 4, 5, 3, 2, 1
                          circuit  1 3 6 2 4 5 3 2 1

  reverse the circuit  ⇒  1 2 3 5 4 2 6 3 1
```

**Read it as:** the stack holds the trail you are still extending, the
emitted list holds the part that is already closed, and popping a
stuck vertex is what glues the second into the first.

- "stuck" — the edge cursor for that vertex has passed every street
- `cir[]` — vertices in emission order; the route is its reverse
- `it[u]` — a cursor into `u`'s street list that only moves forward

**Steps.**

1. Read the streets, counting degrees. **Before** prefix-summing,
   check every degree for evenness; any odd one means `IMPOSSIBLE`.
2. Build a CSR adjacency holding, for each half-edge, both the far
   crossing `to[]` and the edge id `eid[]`.
3. Push `1`. Repeatedly look at the stack top `u`: advance `it[u]`
   past used streets; if an unused one is found, mark its `eid`, push
   the far end; otherwise emit `u` and pop.
4. If fewer than `m + 1` crossings were emitted, some street was
   unreachable from `1` — print `IMPOSSIBLE`.
5. Otherwise print `cir[]` backwards, on one line.

**Invariant.** At every moment the stack spells a trail from crossing
`1` to the current vertex using only unused streets, and `cir[]`
reversed spells a closed trail leaving the stack's top — so gluing the
two gives a valid partial route at all times.

**Why getting stuck is always safe.** With all degrees even, a trail
that starts at `1` can only get stuck *at* `1`: any other vertex it
enters has consumed an odd number of its even-many streets, so one is
always free to leave by. So every emitted segment is a closed loop,
and a closed loop splices into a route without breaking it.

**Why `cc == m + 1` is the connectivity test.** A route of `m` streets
visits `m + 1` crossings counting repeats. If the emitted list is
shorter, the walk exhausted everything reachable from `1` while
streets remained elsewhere — which is exactly "the edges are not all
in one component". No separate BFS is needed.

**Why nothing recurses.** The walk is `m + 1 = 2·10⁵` steps deep, so a
recursive Hierholzer means `2·10⁵` nested frames against the JVM's
`~512 kB` default stack — `StackOverflowError`, which CSES reports as
a runtime error. The explicit `int[] stk` below is the fix; the
toolkit's `1 << 26` stack thread would also work, but an array here is
the same amount of code. Toolkit trap 5.

**The cursor is what keeps it linear.** `it[u]` is initialised once and
only ever advances. Rescanning `u`'s streets on each revisit turns the
walk into `O(m²)` on a graph where one crossing carries most of the
degree — a star-shaped city is exactly that test.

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
        int[] st = new int[n + 2];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a;
            eb[i] = b;
            st[a + 1]++;              // st[v+1] is deg(v) for now
            st[b + 1]++;
        }
        for (int v = 1; v <= n; v++) {
            if ((st[v + 1] & 1) == 1) {       // odd degree
                io.println("IMPOSSIBLE");
                io.flush();
                return;
            }
        }
        for (int v = 0; v <= n; v++) st[v + 1] += st[v];
        int[] to = new int[2 * m], eid = new int[2 * m];
        int[] pos = Arrays.copyOf(st, n + 2);
        for (int i = 0; i < m; i++) {
            int a = ea[i], b = eb[i];
            to[pos[a]] = b; eid[pos[a]++] = i;
            to[pos[b]] = a; eid[pos[b]++] = i;
        }

        boolean[] used = new boolean[m];
        int[] it = Arrays.copyOf(st, n + 1);   // cursor per crossing
        int[] stk = new int[m + 2];            // sized by EDGES
        int[] cir = new int[m + 2];
        int top = 0, cc = 0;
        stk[top++] = 1;
        while (top > 0) {
            int u = stk[top - 1];
            boolean moved = false;
            while (it[u] < st[u + 1]) {
                int e = it[u]++;               // cursor never resets
                if (!used[eid[e]]) {
                    used[eid[e]] = true;
                    stk[top++] = to[e];
                    moved = true;
                    break;
                }
            }
            if (!moved) {                      // stuck: close a loop
                cir[cc++] = u;
                top--;
            }
        }
        if (cc != m + 1) {                     // streets unreachable
            io.println("IMPOSSIBLE");
            io.flush();
            return;
        }
        StringBuilder line = new StringBuilder();
        for (int i = cc - 1; i >= 0; i--) {
            line.append(cir[i]);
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
| Backtracking walk | exponential | `O(m)` | dead past m ≈ 25 |
| Fleury (bridge test) | `O(m(n+m))` | `O(n+m)` | ~600 s — TLE |
| Hierholzer, iterative | `O(n + m)` | `O(n + m)` | `5·10⁵` — AC |

Memory: `to[]` and `eid[]` at `int[4·10⁵]` each, plus `stk[]`, `cir[]`
and `used[]` — about 5 MB.

---

## 7. Gotchas

- **Size `stk` and `cir` by `m`, not by `n`.** The route has `m + 1`
  entries and `m = 2·10⁵` while `n = 10⁵`. An `int[n + 1]` stack
  throws `ArrayIndexOutOfBoundsException` on exactly the tests you
  care about — and it looks like a correct program until then.
- **Mark the edge id, not the vertex pair.** `used[]` is indexed by
  the original edge index so that parallel streets between the same
  two crossings are each walked once. Marking `(u, v)` in a set would
  also be toolkit trap 6 — boxed lookups in a `4·10⁵` loop.
- **Check degree parity before the prefix sum.** `st[v + 1]` holds
  `deg(v)` only until the prefix pass overwrites it. Reordering those
  two loops is a silent correctness bug, not a compile error.
- **Both `IMPOSSIBLE` branches are needed.** Odd degree is caught by
  the parity scan; edges stranded in another component are caught by
  `cc != m + 1`. Dropping either one fails a whole test group.
- **The cursor must survive re-visits.** `it[u]` is copied from `st`
  once. Restarting the scan at `st[u]` each time `u` resurfaces makes
  a star-shaped city quadratic.
- **`m + 1` numbers on one line, one `StringBuilder`.** Up to
  `200 001` values — a `print` per crossing is toolkit trap 2.

---

## 8. Interview angle

- **The probe is "why does getting stuck not ruin the route?"** Give
  the parity argument: with all degrees even, a trail from `1` can
  only strand at `1`, so every emitted piece is a closed loop, and
  loops splice. Candidates who only remember "push, pop, reverse"
  cannot answer this and it shows instantly.
- **Expect "circuit or path?"** The Eulerian *path* variant allows
  exactly two odd-degree vertices and starts at one of them — that is
  CSES 1693 (Teleporters Path) and the directed cousin. Say the
  condition for both; they are one sentence apart.
- **Expect "how do you know it is connected?"** The elegant answer is
  that you do not test it separately — a short emitted list *is* the
  failure. Reaching for an extra BFS works but signals that you have
  not thought about what the walk already proves.
- **Transfers to** LC 332 (Reconstruct Itinerary — directed
  Hierholzer with a sorted adjacency), De Bruijn sequence construction
  (CSES 1692, the very next problem), and genome assembly, where
  contigs are literally Eulerian paths over a k-mer graph.
