# 22. Road Reparation

> **CSES 1675** · [Task page](https://cses.fi/problemset/task/1675)
> **Difficulty** ★★★☆☆ · **Pattern** Minimum spanning tree, Kruskal
> with DSU
> **LeetCode cousin** LC 1135 Connecting Cities With Minimum Cost —
> the same MST, same disconnected-input check
> **Harness** FastIO required

---

## 1. The problem

`n` cities, `m` two-way roads, each with a reparation cost. Repair the
cheapest set of roads such that every city can reach every other city.

**Input.** First line `n` and `m`. Then `m` lines `a b c` — a two-way
road between `a` and `b` costing `c`. Every road joins two different
cities and there is at most one road per pair.

**Output.** One integer: the minimum total reparation cost, or
`IMPOSSIBLE` if the cities cannot all be connected.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Limits | 1.00 s · **128 MB** |

**Example.**

```
Input
5 6
1 2 3
2 3 5
2 4 2
3 4 8
5 1 7
5 4 4

Output
14
```

Repairing `2—4` (2), `1—2` (3), `5—4` (4) and `2—3` (5) connects all
five cities for `14`. Any cheaper set leaves someone stranded.

---

## 2. What is really being asked

**This is connectivity, not distance.** "A decent route between any
two cities" only demands that the repaired subgraph be connected — it
says nothing about route length. That single reading rules out
Dijkstra, Floyd-Warshall and every shortest-path idea, which is where
most first attempts go wrong.

**Cheapest connecting subgraph = minimum spanning tree.** A connected
subgraph on `n` cities needs at least `n − 1` edges, and any extra
edge closes a cycle whose most expensive member can be dropped without
disconnecting anything. So the optimum is a tree, and the cheapest
tree is the MST.

**Kruskal over Prim, for two reasons.** The graph is sparse
(`m = 2·10⁵`), so sorting edges is cheap; and Kruskal's edge counter
hands you the `IMPOSSIBLE` test for free — if fewer than `n − 1`
edges were accepted, the graph was never connected.

**The cut property is why greedy works.** For any split of the cities
into two groups, the cheapest edge crossing that split belongs to some
MST. Kruskal takes edges cheapest-first and skips any that would close
a cycle, so every edge it accepts is exactly such a crossing edge.

---

## 3. Brute force

**The honest first idea: try every subset of roads, keep the cheapest
one that connects everything.** Correct, and it is what "minimum cost
subset" literally says.

**Cost.** Time `O(2ᵐ · (n + m))`, space `O(n + m)`.

```
2ᵐ = 2²·¹⁰⁵ subsets — more than atoms in the universe
even m = 60 would already exceed 10¹⁸ subsets
Java does ~10⁸ simple ops/s  ⇒  TLE by any measure
```

**Read it as:** the search space is exponential in the number of
roads, not the number of cities, so even a tiny graph is out of
reach — this is a problem where greedy is not an optimisation, it is
the only thing that runs at all.

- `2ᵐ` — subsets of `m` roads
- `n + m` — one connectivity check per subset

**The near-miss worth naming: Prim with a binary heap.** Also correct,
also `O(m log n)`. It loses here only on ergonomics: it needs an
adjacency structure instead of a flat edge array, and detecting a
disconnected input means separately checking that all `n` cities got
popped. Kruskal's accepted-edge counter is one `int`.

---

## 4. Optimal approach

Sort all edges by cost, sweep them cheapest-first, and accept an edge
only when its endpoints are in different DSU components.

```
   sorted edges       DSU components after the step     total
   ────────────       ─────────────────────────────     ─────
   2 : 2—4  take      {2,4} {1} {3} {5}                     2
   3 : 1—2  take      {1,2,4} {3} {5}                       5
   4 : 5—4  take      {1,2,4,5} {3}                         9
   5 : 2—3  take      {1,2,3,4,5}                          14
   7 : 5—1  skip      endpoints already together           14
   8 : 3—4  skip      endpoints already together           14

   accepted = 4 = n − 1  ⇒  connected  ⇒  print 14
```

```
        ┌───┐  3   ┌───┐  5   ┌───┐
        │ 1 │──────│ 2 │──────│ 3 │
        └───┘      └─┬─┘      └───┘
                     │ 2
                  ┌──┴──┐  4   ┌───┐
                  │  4  │──────│ 5 │
                  └─────┘      └───┘
        the four accepted edges, total 2+3+4+5 = 14
```

**Read it as:** the sweep never reconsiders a decision — once an edge
is skipped it is skipped forever, because any later edge that could
have replaced it is at least as expensive.

- DSU — disjoint set union, the "which component am I in" structure
- `n − 1` — the edge count of a spanning tree on `n` cities

**Steps.**

1. Read each road into `ea[i]`, `eb[i]` and pack its cost with its
   index into one `long`: `key = (cost << 20) | i`. Cost lands in the
   high bits, so plain numeric order on the `long` is cost order.
2. Shuffle the `long[]`, then `Arrays.sort` it — toolkit §4.2, since
   dual-pivot quicksort on primitives has an adversarial worst case.
3. Initialise DSU with `par[v] = v`, `sz[v] = 1`.
4. Sweep in order. Unpack the index, `find` both endpoints. Same root
   means the edge closes a cycle — skip it. Different roots means
   union by size, add the cost to a `long` total, and increment the
   accepted counter.
5. Stop early once `n − 1` edges are accepted. Print the total if the
   counter reached `n − 1`, otherwise print `IMPOSSIBLE`.

**Invariant.** After processing any prefix of the sorted edges, the
accepted set is a minimum spanning forest of exactly that prefix —
which is why the final answer is optimal for the whole edge list.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int[] par, sz;

    static int find(int x) {             // iterative path halving
        while (par[x] != x) {
            par[x] = par[par[x]];
            x = par[x];
        }
        return x;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        long[] key = new long[m];

        for (int i = 0; i < m; i++) {
            ea[i] = io.nextInt();
            eb[i] = io.nextInt();
            long c = io.nextInt();
            key[i] = (c << 20) | i;      // cost high, index low
        }

        Random rnd = new Random();       // kill quicksort's worst
        for (int i = m - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = key[i]; key[i] = key[j]; key[j] = t;
        }
        Arrays.sort(key);

        par = new int[n + 1];
        sz = new int[n + 1];
        for (int v = 1; v <= n; v++) { par[v] = v; sz[v] = 1; }

        long total = 0;
        int used = 0;
        for (int k = 0; k < m && used < n - 1; k++) {
            int i = (int) (key[k] & ((1 << 20) - 1));
            int ra = find(ea[i]), rb = find(eb[i]);
            if (ra == rb) continue;      // would close a cycle
            if (sz[ra] < sz[rb]) { int s = ra; ra = rb; rb = s; }
            par[rb] = ra;
            sz[ra] += sz[rb];
            total += key[k] >>> 20;      // unpack the cost
            used++;
        }

        if (used == n - 1) io.println(total);
        else io.println("IMPOSSIBLE");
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
| Every subset of roads | `O(2ᵐ·(n+m))` | `O(n+m)` | never finishes |
| Prim + binary heap | `O(m log n)` | `O(n+m)` | AC, more code |
| Kruskal + DSU | `O(m log m)` | `O(n+m)` | `3.6·10⁶` — AC |

Sorting `2·10⁵` longs dominates; the DSU sweep is `O(m α(n))`, where
`α` (alpha) is the inverse Ackermann function — below 5 for any input
that fits in this universe, so effectively constant.

---

## 7. Gotchas

- **The total is a `long`.** `(n − 1) · c = 99 999 × 10⁹ ≈ 10¹⁴`,
  which is `5·10⁴` times past `int`. Toolkit trap 3, and the single
  most common wrong answer on this problem — an `int` total silently
  wraps and prints a negative number.
- **128 MB, not the usual 512.** This is the tightest memory limit in
  the folder. The solution above uses about 5 MB of flat arrays; an
  `Edge` object per road plus `Arrays.sort` with a `Comparator` adds
  an object header and a boxed comparison path for each of `2·10⁵`
  edges and is where people hit the cap.
- **`IMPOSSIBLE` is spelled out, not `-1`.** Uppercase, alone on the
  line, nothing else printed before it. Its neighbour CSES 1160 uses
  `-1` for the same situation — do not mix them up.
- **Count accepted edges, do not re-run a connectivity check.**
  `used == n − 1` is the whole test. It also makes `n = 1` correct for
  free: zero edges needed, total `0`.
- **Shuffle before sorting primitives.** Toolkit §4.2: dual-pivot
  quicksort on a `long[]` has an `O(n²)` adversarial case, and the fix
  is eleven characters of Fisher-Yates. `Arrays.sort(Long[])` would be
  safe but boxes `2·10⁵` values into the 128 MB budget.
- **`find` is iterative on purpose.** Recursive path compression is
  shallow in practice, but path *halving* in a `while` loop is the
  same asymptotics with zero stack risk (toolkit trap 5) and no
  method-call overhead in the hot loop.

---

## 8. Interview angle

- **The probe is whether you name MST instead of shortest path.** Say
  "every pair must be *connected*, not *close*" out loud. Candidates
  who reach for Dijkstra here have pattern-matched on the word
  "route" rather than read the requirement.
- **Expect "why is greedy optimal?"** Give the cut property in one
  sentence: the cheapest edge crossing any partition is in some MST,
  and Kruskal only ever accepts such edges. Then offer the exchange
  argument as the proof sketch if they push.
- **Follow-up: maximum spanning tree, or the second-best MST.** The
  first is the same code with the sort reversed; the second needs the
  max edge on the tree path between every non-tree edge's endpoints —
  a genuinely harder question worth recognising by name.
- **Transfers to** LC 1135 and LC 1584 (MST on implicit complete
  graphs), and to CSES 1676 Road Construction, which is this DSU run
  online while reporting component counts after every road.
